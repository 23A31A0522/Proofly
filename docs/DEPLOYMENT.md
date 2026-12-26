# Deployment

> Development is on **Windows** (see [SETUP.md](SETUP.md)). This document
> targets a **Linux server** for deployment, so its commands are bash and its
> service unit is systemd. That split is deliberate, not an oversight.

What has to change before Proofly faces anything other than localhost.

This document is deliberately blunt about what is **not** production-ready.
Several items below are real gaps, not configuration — they need code.

---

## Blockers

Do not deploy to a public address until these are done.

### 1. Serve both halves from one origin

Development works because Vite proxies `/api` to the backend, so the browser
sees one origin. **There is no CORS configuration in this application.** Split
the two across hosts and every request fails in the browser.

The simplest fix keeps it that way in production: build the frontend and serve
it from the same host as the API, with a reverse proxy sending `/api` to the
backend and everything else to the static files.

```nginx
server {
    listen 443 ssl;
    server_name proofly.example.com;

    root /var/www/proofly;

    # The SPA: unknown paths return index.html so client-side routes work.
    location / {
        try_files $uri $uri/ /index.html;
    }

    location /api/ {
        proxy_pass http://127.0.0.1:8080;
        proxy_set_header Host              $host;
        proxy_set_header X-Real-IP         $remote_addr;
        proxy_set_header X-Forwarded-For   $proxy_add_x_forwarded_for;
        proxy_set_header X-Forwarded-Proto $scheme;
    }

    client_max_body_size 12m;   # must not be below the app's upload limit
}
```

If you must split the hosts, add an explicit CORS policy in `SecurityConfig`
with a fixed allow-list of origins. Never `*` — the API uses an `Authorization`
header, and a wildcard with credentials is both refused by browsers and wrong.

### 2. Make the forwarded IP real

Behind any proxy, every audit row records the **proxy's** address, so the
trail cannot tell two users apart. Set:

```properties
server.forward-headers-strategy=framework
```

Only once the proxy is actually setting `X-Forwarded-For` and is trusted to
overwrite a client-supplied one. Enabling this while directly exposed lets a
caller forge their own audit entries.

### 3. Turn off the development noise

`application.properties` ships with SQL logging on, which is useful locally and
a performance and privacy problem in production — it writes query parameters to
the log.

```properties
spring.jpa.show-sql=false
spring.jpa.properties.hibernate.format_sql=false
```

`spring-boot-devtools` is already absent from the packaged jar — it is
`optional` in the POM and Boot's repackaging excludes it. Verified by
inspecting the built artifact, so there is nothing to do here; re-check only if
that dependency's scope changes.

### 4. Generate a new signing key

A fresh key for the deployment, never the one used in development, and never in
a file inside the repository:

```bash
openssl rand -base64 48
```

Rotating it signs everyone out, which is the intended behaviour if a key leaks.

### 5. Use a database account that is not root

The application needs `SELECT, INSERT, UPDATE, DELETE` on its own schema, plus
the DDL rights Flyway needs to migrate:

```sql
CREATE USER 'proofly'@'%' IDENTIFIED BY '...';
GRANT SELECT, INSERT, UPDATE, DELETE, CREATE, ALTER, INDEX, REFERENCES
  ON proofly_db.* TO 'proofly'@'%';
```

No `DROP`, and nothing outside `proofly_db`. Set `spring.datasource.username`
accordingly — it is currently hard-coded to `root`.

### 6. Put storage somewhere that survives

`proofly.storage.root` defaults to a path **relative to the working
directory**, which under systemd or a container is rarely where you think.

```properties
proofly.storage.root=/var/lib/proofly/documents
```

It must be an absolute path on a volume that survives a redeploy, backed up
alongside the database. The two are a matched pair: a database restored to a
different point in time than the files leaves version rows pointing at files
that do not exist.

---

## Known gaps that need code

These cannot be configured away. They are listed in the README too; this is
what each would take.

| Gap | Risk | What it needs |
|---|---|---|
| **No rate limiting on sign-in** | Unlimited password guessing. Attempts are audited, not slowed. | Bucket4j or a filter counting failures per email and per IP, with a lockout. |
| **Tokens in `localStorage`** | Any XSS reads the token. | httpOnly, Secure, SameSite cookie plus CSRF tokens. |
| **Password change does not end sessions** | A reset cannot lock out a compromised session before the token expires. | A `token_version` column on users, included in the JWT and compared on every request. |
| **No upload content inspection** | A `.txt` may hold arbitrary bytes. | Apache Tika or similar, checking real content against the extension. |
| **No refresh tokens** | 15-minute tokens mean frequent re-authentication. | A refresh token with rotation and server-side revocation. |

The first two are the ones that matter most on a public deployment.

---

## Building

```bash
# Backend -> backend/target/proofly-backend-0.0.1-SNAPSHOT.jar
cd backend && ./mvnw clean package

# Frontend -> frontend/dist/
cd frontend && npm ci && npm run build
```

`./mvnw package` runs the test suite, so a failing test stops the build. That
is intentional — keep it that way in CI.

Copy `frontend/dist/` to the web root and run the jar:

```bash
java -jar proofly-backend-0.0.1-SNAPSHOT.jar
```

## Running as a service

```ini
# /etc/systemd/system/proofly.service
[Unit]
Description=Proofly
After=network.target mysql.service

[Service]
User=proofly
WorkingDirectory=/opt/proofly
ExecStart=/usr/bin/java -jar /opt/proofly/proofly-backend.jar
EnvironmentFile=/etc/proofly/proofly.env
Restart=on-failure

# The process needs to write uploads and nothing else.
NoNewPrivileges=true
PrivateTmp=true
ProtectSystem=strict
ReadWritePaths=/var/lib/proofly

[Install]
WantedBy=multi-user.target
```

`/etc/proofly/proofly.env` holds the secrets and must be `chmod 600`, owned by
root, and outside the repository.

## Checklist

- [ ] One origin, or an explicit CORS allow-list
- [ ] TLS terminating at the proxy; HTTP redirected
- [ ] `server.forward-headers-strategy=framework`, proxy sets `X-Forwarded-For`
- [ ] SQL logging off
- [ ] A new `JWT_SECRET`, not the development one
- [ ] A non-root database user, limited to `proofly_db`
- [ ] `proofly.storage.root` absolute, on a persistent volume
- [ ] Database **and** storage backed up together
- [ ] Secrets in an environment file, `chmod 600`, never committed
- [ ] `PROOFLY_ADMIN_PASSWORD` unset after the first start
- [ ] `PROOFLY_ADMIN_RESET` unset — it re-resets on every restart
- [ ] `client_max_body_size` at or above the application's upload limit
- [ ] Rate limiting in front of `/api/auth/login`, at the proxy if not in code
- [ ] Flyway migrations applied by the deploy, with a rollback plan

## Verifying a deployment

```bash
# Reaches the app: a 400 listing the blank fields.
curl -s -X POST https://proofly.example.com/api/auth/login \
  -H 'Content-Type: application/json' -d '{}'

# Must be 401 -- not 403.
curl -o /dev/null -w '%{http_code}\n' https://proofly.example.com/api/users/me
```

That second one is worth checking explicitly: a **403 instead of 401 means the
authentication entry point is not wired**, which is a real misconfiguration
rather than a cosmetic one.

Note that a `GET` on the login URL returns 401, not 405 — `permitAll` there is
scoped to `POST` on purpose, so the URL is not readable without a token. That
is correct behaviour, not a fault.

Then sign in and upload a file. If uploads fail but everything else works, it
is almost always the proxy's body-size limit.
