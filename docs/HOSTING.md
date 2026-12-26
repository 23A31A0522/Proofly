# Deploying to a free host

Getting a public URL for Proofly, on free tiers, with no payment method.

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
    R -->|"TLS, port 4000"| DB[("TiDB Cloud Starter<br/>MySQL-compatible, free")]
    R --> V["/data/documents<br/>container filesystem/"]
```

One origin means **no CORS configuration is needed**, which matters because
this application has none. Split the frontend onto Netlify and the API onto
Render and every request fails in the browser.

---

## 1. The database — TiDB Cloud Starter

Render's free tier has no MySQL, so the database is hosted separately.

**Aiven is not an option on a free tier.** Its cheapest MySQL is Developer-1
at $5/month; the "free credits" advertised at signup are a trial that
expires. An earlier version of this guide said otherwise and was wrong.

[tidbcloud.com](https://tidbcloud.com) gives a **Starter** instance free with
no credit card: 5 GiB of row-based storage and 50M request units a month.
Set the **Monthly Spending Limit to $0** — at zero, exhausting the free quota
throttles the instance rather than billing it.

Two settings matter when creating it:

| Setting | Value | Why |
|---|---|---|
| Plan | **Starter** | The only free one. The form defaults to Essential, at $560/month |
| Compatibility Mode | **MySQL Compatible** | It also offers PostgreSQL, which this application cannot use |

### Does MySQL-compatible actually work here?

TiDB is not MySQL; it reimplements the wire protocol and most of the
behaviour. That deserves testing rather than trust, because Flyway writes DDL
and Hibernate runs in `validate` mode, refusing to start if the tables
disagree with the entities.

It was tested, against TiDB v8.5.3:

- the server identifies itself as `8.0.11-TiDB-v8.5.3-serverless`, so
  Connector/J and Flyway both treat it as MySQL 8.0
- all **5 migrations applied** cleanly, creating all six tables
- Hibernate's **`validate` passed** — entities and migrated schema agree
- the application **started**, then answered 400 on an invalid login and 401
  on an unauthenticated request

If a future migration uses something TiDB lacks, it will fail loudly at
startup rather than corrupt anything, and repeating the test above catches it.

### Create the database

Flyway creates the tables but not the database, so make it once by hand.
Take the host, port and user from the instance's **Connect** dialog, under
the **Parameters** tab — copy the `PASSWORD` row's value specifically, not
the whole Connection String, which bundles every field into one long line.

```powershell
mysql -h <host> -P 4000 -u <user>.root -p --ssl-mode=VERIFY_IDENTITY -e "CREATE DATABASE IF NOT EXISTS proofly_db CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;"
```

TiDB's public endpoint **requires TLS**, so the JDBC URL must ask for it.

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
| `DB_URL` | `jdbc:mysql://<host>:4000/proofly_db?sslMode=VERIFY_IDENTITY` |
| `DB_USERNAME` | the TiDB user, which ends in `.root` |
| `DB_PASSWORD` | from the Connect dialog |
| `JWT_SECRET` | a fresh Base64 key — **not** the development one |
| `PROOFLY_ADMIN_EMAIL` | the first administrator |
| `PROOFLY_ADMIN_PASSWORD` | a strong one; this account is on the public internet |

`PORT` is injected by Render and the application already reads it.

**Both admin variables are required.** Supply only the password and the
application starts normally but creates no administrator, logging:

> No ADMIN account exists and no bootstrap credentials were supplied.

Generate the signing key with PowerShell, and **do not reuse the development
one** — a key that has been in a shell history and a terminal scrollback is
not a secret any more:

```powershell
$rng = [System.Security.Cryptography.RandomNumberGenerator]::Create(); $bytes = New-Object byte[] 48; $rng.GetBytes($bytes); [Convert]::ToBase64String($bytes)
```

Once the first deploy succeeds, **remove `PROOFLY_ADMIN_PASSWORD`**. It is
only read when no administrator exists.

## 4. Check it came up

```powershell
curl.exe -s -X POST https://<your-app>.onrender.com/api/auth/login -H "Content-Type: application/json" -d "{}"
```

A **400** listing the blank fields is the healthy answer: the container is
up, routing works, the body parsed and validation ran. Connection refused or
a 502 means it is still starting or the build failed — read the Render logs
from the top for the first Flyway line.

---

## What you are accepting on a free tier

Say these out loud in a demo before anyone finds them. Both are the host's
limits, not defects in the application.

### It sleeps, and waking is slow

Render's free instances spin down after about 15 minutes idle. The next
request has to start a container *and* boot Spring Boot. Against TiDB the
application took **50 seconds** to start on a developer machine; on a small
free instance, expect longer.

**Open the link five minutes before the demo and leave the tab open.** A cold
start in front of an examiner is a minute of blank screen with nothing to say.

### Uploaded files do not survive a restart

Documents are stored on the container filesystem, which Render's free tier
does not persist. After a redeploy or an idle restart, the database still
lists every document but the files are gone, so downloads fail.

The fix is real work, not a setting: `FileStorageService` would need to write
to object storage (S3, R2) instead of a local path. It is the honest answer to
"what would you do next", and it is already in the README's limitations.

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
