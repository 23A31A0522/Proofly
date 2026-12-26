# Deploying to a free host

Getting a public URL for Proofly, using free tiers only.

This is the quick route, meant for a demo link. [DEPLOYMENT.md](DEPLOYMENT.md)
covers what a real production deployment would need, and several of those
items are deliberately skipped here.

---

## The shape of it

The repository root holds a `Dockerfile` that builds **one image** containing
both halves: the React build is copied into the Spring Boot jar's static
resources, and Spring serves it.

```mermaid
flowchart LR
    U["Visitor"] --> R["Render web service<br/>one container, one URL"]
    R -->|"TLS"| DB[("Aiven MySQL 8<br/>free plan")]
    R --> V["/data/documents<br/>container filesystem/"]
```

One origin means **no CORS configuration is needed**, which matters because
this application has none. Split the frontend onto Netlify and the API onto
Render and every request fails in the browser.

---

## 1. The database — Aiven

Render's free tier has no MySQL, so the database is hosted separately.
[aiven.io](https://aiven.io) offers a free MySQL 8 plan.

Use **MySQL**, not PostgreSQL or a MySQL-compatible engine. The migrations and
Hibernate's `validate` mode are tested against real MySQL 8 and H2 in MySQL
mode; something merely compatible is a risk nobody needs on a deadline.

After the service is created, from its connection details you need the host,
port, user and password. Then create the database:

```powershell
mysql -h <host> -P <port> -u <user> -p --ssl-mode=REQUIRED -e "CREATE DATABASE proofly_db CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;"
```

Flyway creates the tables on first start; it does not create the database.

## 2. The application — Render

At [render.com](https://render.com): **New → Web Service**, connect the GitHub
repository, and choose:

| Setting | Value |
|---|---|
| Language / Runtime | **Docker** |
| Dockerfile path | `./Dockerfile` |
| Docker build context | `.` (the repository root, not `backend/`) |
| Instance type | Free |

The build context matters. The Dockerfile copies from both `frontend/` and
`backend/`, so it must be built from the root.

## 3. Environment variables

Set these on the Render service before the first deploy.

| Variable | Value |
|---|---|
| `DB_URL` | `jdbc:mysql://<host>:<port>/proofly_db?sslMode=REQUIRED` |
| `DB_USERNAME` | the Aiven user |
| `DB_PASSWORD` | the Aiven password |
| `JWT_SECRET` | a fresh Base64 key — **not** the one used in development |
| `PROOFLY_ADMIN_EMAIL` | the first administrator |
| `PROOFLY_ADMIN_PASSWORD` | a strong one; this account is on the public internet |
| `PROOFLY_ADMIN_NAME` | the administrator's display name |

`PORT` is injected by Render and the application already reads it.

Generate the signing key with PowerShell, and **do not reuse the development
one** — a key that has been on a laptop, in a shell history and in a terminal
scrollback is not a secret any more:

```powershell
$rng = [System.Security.Cryptography.RandomNumberGenerator]::Create(); $bytes = New-Object byte[] 48; $rng.GetBytes($bytes); [Convert]::ToBase64String($bytes)
```

Once the first deploy succeeds, **remove `PROOFLY_ADMIN_PASSWORD`**. It is
only read when no administrator exists, and leaving a password in a
dashboard it is no longer needed in serves no purpose.

## 4. Check it came up

```powershell
curl.exe -s -X POST https://<your-app>.onrender.com/api/auth/login -H "Content-Type: application/json" -d "{}"
```

A **400** listing the blank fields is the healthy answer: the container is
up, routing works, the body parsed and validation ran. Connection refused or
a 502 means it is still starting or the build failed — read the Render logs
from the top for the first Flyway line.

Then open the URL in a browser and sign in.

---

## What you are accepting on a free tier

Say these out loud in a demo before anyone finds them. Both are the host's
limits, not defects in the application.

### It sleeps, and waking is slow

Render's free instances spin down after about 15 minutes idle. The next
request has to start a container *and* boot Spring Boot, which on a small
free instance is comfortably **over a minute**.

**Open the link five minutes before the demo and leave the tab open.** A cold
start in front of an examiner is a minute of blank screen with nothing to say.

### Uploaded files do not survive a restart

Documents are stored on the container filesystem, which Render's free tier
does not persist. After a redeploy or an idle restart, the database still
lists every document but the files are gone, so downloads fail.

The fix is real work, not a setting: `FileStorageService` would need to write
to object storage (S3, R2) instead of a local path. It is the honest answer to
"what would you do next", and it is already listed in the README's limitations.

For a demo, upload a document **during** the demo rather than relying on one
uploaded earlier. That is the more convincing thing to show anyway.

### The sign-in endpoint is public and unthrottled

There is no rate limiting — [DEPLOYMENT.md](DEPLOYMENT.md) lists it as a gap
needing code. On a public URL that means unlimited password guessing, so the
administrator password must be a real one. Attempts are recorded in the audit
trail, which is worth showing, but recording is not preventing.

---

## Afterwards

Put the URL at the top of the README so it is the first thing a visitor sees,
and keep the repository link in the demo as well: the deployed app shows that
it runs, the repository shows how it was built.
