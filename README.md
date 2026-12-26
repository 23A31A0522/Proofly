# Proofly

**Document version control and approval workflow.**

Proofly is a document lifecycle system: upload a document, revise it through
tracked versions, compare any two of them line by line, route it to a reviewer
for approval, and keep an immutable record of everything that happened to it.

Built as a full-stack application — Spring Boot 4 REST API and a React
single-page frontend — with authentication, role-based access control and an
append-only audit trail.

**Live demo — [proofly-xyva.onrender.com](https://proofly-xyva.onrender.com)**

Hosted on a free tier, so the first request after a quiet spell wakes the
instance and can take a minute. Uploaded files do not survive a restart there;
that limitation and the rest of the hosting trade-offs are written up in
[docs/HOSTING.md](docs/HOSTING.md).

---

## Screenshots

### Version comparison

Two versions side by side — both sets of line numbers, so you can see where
content moved as well as what changed — with the review history underneath.

![Comparing two versions of a document](docs/screenshots/version-diff.jpg)

### Documents

Each document shows its current version and where it sits in the lifecycle.

![The document list](docs/screenshots/documents.jpg)

### Approvals

The reviewer's queue. A decision is tied to the exact version submitted, not
just the document.

![The reviewer's approval queue](docs/screenshots/approvals.jpg)

### Audit trail

Append-only. Entries are never edited or deleted, and the actor's email *and
role* are snapshotted as they were at the time — so a later rename or
demotion cannot rewrite history. Failed sign-ins are recorded too.

![The audit trail](docs/screenshots/audit.jpg)

### User administration

Roles and access, admin only. An admin cannot demote or deactivate themselves,
so the last admin cannot be locked out.

![User administration](docs/screenshots/users.jpg)

---

## Contents

- [Screenshots](#screenshots)
- [What it does](#what-it-does)
- [Stack](#stack)
- [Quick start](#quick-start)
- [Architecture](#architecture)
- [API](#api)
- [Testing](#testing)
- [Project layout](#project-layout)
- [Known limitations](#known-limitations)
- [Documentation](#documentation)

---

## What it does

### Documents and versions

Every document carries its full history. The first upload is version 1 — there
is no document without a version — and each revision appends another. Nothing
is ever overwritten.

**Restoring an old version appends it as a new one.** Restoring v1 while v3 is
current produces v4 with v1's content; v1 through v3 remain readable and
downloadable. History only ever moves forwards.

The status a document is in decides what may be done to it:

```mermaid
stateDiagram-v2
    [*] --> DRAFT: first upload creates v1
    DRAFT --> PENDING_APPROVAL: submit for review
    PENDING_APPROVAL --> APPROVED: reviewer approves
    PENDING_APPROVAL --> REJECTED: reviewer rejects
    REJECTED --> PENDING_APPROVAL: revise, then resubmit
    DRAFT --> ARCHIVED: archive
    APPROVED --> ARCHIVED: archive
    REJECTED --> ARCHIVED: archive

    note right of PENDING_APPROVAL
        Content is frozen, and the
        document cannot be archived
        while a review is open.
    end note
```

Content may only change in **DRAFT** or **REJECTED**. Anything else is a 409,
so an approver can trust that the bytes they approved are still the bytes on
record.

### Comparison

Any two versions of a text document can be compared line by line, with both
versions' line numbers shown side by side so you can see where content moved
as well as what changed.

The diff is a hand-written longest-common-subsequence implementation with no
external dependency. It trims the common prefix and suffix before running, so
a one-line edit in a 50,000-line file does not build a table over the whole
file, and it declines rather than attempts a comparison whose differing region
is too large to hold in memory.

### Approvals

A document is submitted to a named reviewer, which freezes its content — an
approver can trust that the bytes they approved are still the bytes on record.
An approval points at the **exact version** submitted, not merely at the
document, so every decision is traceable to what the reviewer actually saw.

```mermaid
sequenceDiagram
    actor Author
    participant API as Spring Boot API
    participant DB as MySQL
    actor Reviewer

    Author->>API: POST /api/approvals
    API->>DB: approval PENDING, document PENDING_APPROVAL
    API->>DB: notification for the reviewer
    Note over API,DB: the document's content is now frozen

    Reviewer->>API: GET /api/approvals
    Reviewer->>API: PATCH the decision

    alt approved
        API->>DB: approval APPROVED, document APPROVED
    else rejected, with comments
        API->>DB: approval REJECTED, document REJECTED
        Note over DB: editable again, so the author can revise
    end

    API->>DB: notification for the author
```

Rejection returns the document to an editable state with the reviewer's
reasons attached; approval leaves it frozen. Decided requests are never
rewritten, so the approvals table *is* the review history.

### Audit trail

Every significant action is recorded: sign-ins and failed sign-ins, user
administration, uploads, downloads, version changes and approval decisions.

The trail is append-only — there is no update or delete path anywhere in the
application — and the actor's email and role are **snapshotted at the time of
the event**, so a later rename or demotion cannot rewrite history.

### Roles

| | ADMIN | MANAGER | EMPLOYEE |
|---|:---:|:---:|:---:|
| Own documents | ✅ | ✅ | ✅ |
| See all documents | ✅ | ✅ | — |
| Edit others' documents | ✅ | — | — |
| Review and decide approvals | ✅ | ✅ | — |
| Manage users | ✅ | — | — |
| Read the audit trail | ✅ | — | — |

Registration always creates an EMPLOYEE; the role is never selectable by the
person registering. Admins are created by another admin or by the bootstrap
described in [the setup guide](docs/SETUP.md).

---

## Stack

**Frontend** — React 19, TypeScript, Vite 8, React Router 7. No CSS framework
and no component library: the interface is a single hand-written stylesheet.
`react-router-dom` is the only runtime dependency beyond React itself.

**Backend** — Java 21, Spring Boot 4.2, Spring Security 7, Spring Data JPA /
Hibernate 7, Flyway, JJWT, BCrypt. Tested with JUnit 5, MockMvc and H2.

**Database** — MySQL 8.4. The schema is owned by Flyway migrations rather than
generated by Hibernate, which runs in `validate` mode and refuses to start if
the entities and the tables disagree.

### How it fits together

```mermaid
flowchart LR
    B["Browser<br/>React 19 + TypeScript"]
    A["Spring Boot 4<br/>REST API"]
    DB[("MySQL 8.4<br/>six tables")]
    FS["File storage<br/>on disk"]

    B -->|"/api/** with a Bearer token"| A
    A -->|"JPA / Hibernate"| DB
    A -->|"UUID-named files"| FS
```

Documents are stored as files on disk, never as rows in MySQL. The database
holds the metadata — who owns what, which version is current, who approved it
— and each version row points at one file. Keeping bytes out of the database
means a 10 MB upload does not become a 10 MB row.

---

## Quick start

You need **Java 21**, **Node 20+** and a running **MySQL 8**. The commands
below are **PowerShell on Windows**, which is what the project is developed
and demonstrated on.

```powershell
mysql -u root -p -e "CREATE DATABASE proofly_db CHARACTER SET utf8mb4;"
```

**Backend** — from `backend/`. The signing key must be Base64 and at least 32
bytes decoded; Windows has no `openssl`, so this uses .NET:

```powershell
$rng = [System.Security.Cryptography.RandomNumberGenerator]::Create(); $bytes = New-Object byte[] 48; $rng.GetBytes($bytes); $env:JWT_SECRET = [Convert]::ToBase64String($bytes)
```

```powershell
$secure = Read-Host "MySQL password" -AsSecureString; $env:DB_PASSWORD = [System.Net.NetworkCredential]::new("", $secure).Password
```

```powershell
$env:PROOFLY_ADMIN_EMAIL = "you@example.com"
```

```powershell
$secure = Read-Host "First admin password" -AsSecureString; $env:PROOFLY_ADMIN_PASSWORD = [System.Net.NetworkCredential]::new("", $secure).Password
```

```powershell
.\mvnw.cmd spring-boot:run
```

Flyway creates the schema on first start, and the bootstrap creates your first
administrator.

**Frontend** — from `frontend/`, in a second PowerShell window:

```powershell
npm install
```

```powershell
npm run dev
```

Open <http://localhost:5173> and sign in with the admin credentials above.

The full walkthrough, including troubleshooting, is in
**[docs/SETUP.md](docs/SETUP.md)**.

---

## Architecture

### Authentication

Stateless JWT. There is no server-side session and no `UserDetailsService` —
Boot's default in-memory user is explicitly excluded so no accidental account
can exist.

A request carries a bearer token; a filter validates it, loads the user,
checks the account is still active, and places the `User` entity itself into
the security context. Controllers receive a real entity rather than a
`UserDetails` wrapper.

Two details that are easy to get wrong and are deliberately handled:

- A dedicated **authentication entry point** returns 401. Without one, Spring
  falls back to `Http403ForbiddenEntryPoint` and *every* unauthenticated
  request returns a misleading 403.
- `/error` is permitted. Boot forwards unhandled errors to `/error` on a
  dispatch that security filters skip by default, so a plain 404 surfaces as a
  confusing 403 if that path is protected.

### Authorization

Two independent layers, and the UI is not one of them:

1. `@PreAuthorize` on administrative endpoints, enforced by method security.
2. Ownership checks inside the services, for the rules a role cannot express
   — "your own documents", "the reviewer this was assigned to".

**A caller who may not see a row gets 404, not 403**, so resource ids cannot be
enumerated by probing. The frontend hides what you cannot use, but every rule
is enforced again on the server; the client is never the authority.

### File storage

Uploaded files live on disk, outside the database, under a single service that
owns every filesystem rule.

- The uploaded filename is **never** used as a path. Files are written as
  `UUID.ext` and the original name is kept only as display metadata.
- An extension allow-list is the gate. The browser-supplied content type is
  not trusted, and the download content type is derived from the stored
  extension.
- Downloads are always sent as attachments with `nosniff`.
- SHA-256 per version — which is also how an identical comparison is settled
  without reading either file.
- A file is written before the row that references it, so the service registers
  a transaction hook that deletes the file if the transaction does not commit.
  No orphans.

### Schema

Flyway owns the schema and Hibernate is set to `validate`, so an entity can
never silently diverge from the database. Five migrations: users, documents and
versions, approvals, audit logs, notifications.

```mermaid
erDiagram
    users ||--o{ documents : "owns"
    users ||--o{ approvals : "requests and decides"
    users ||--o{ notifications : "receives"
    documents ||--o{ document_versions : "has many"
    document_versions ||--o{ approvals : "is reviewed in"

    audit_logs {
        bigint actor_id "no foreign key"
        varchar actor_email "snapshotted"
        varchar actor_role "snapshotted"
    }
```

`audit_logs` stands alone on purpose. It has **no foreign keys**, so the trail
outlives the rows it describes — deleting a user cannot take their history
with it — and the actor's email and role are copied in at the time of the
event rather than joined at read time, so a later rename or demotion does not
rewrite what happened.

`notifications` takes the opposite choice and *is* foreign-keyed to `users`
with a cascade: an audit row must survive its actor, an unread marker is
worthless without one.

Migrations are exercised by the test suite against H2 in MySQL mode, so they
are verified on every run rather than only in production.

---

## API

All endpoints are under `/api`. Everything except `/api/auth/**` requires a
bearer token.

| Method | Path | Who |
|---|---|---|
| `POST` | `/api/auth/register` | anyone (always creates EMPLOYEE) |
| `POST` | `/api/auth/login` | anyone |
| `GET` | `/api/users/me` | any signed-in user |
| `GET` | `/api/users/reviewers` | any signed-in user (id, name, role only) |
| `GET` | `/api/users` | ADMIN |
| `POST` | `/api/users` | ADMIN |
| `PUT` | `/api/users/{id}` | ADMIN |
| `PATCH` | `/api/users/{id}/role` | ADMIN |
| `PATCH` | `/api/users/{id}/status` | ADMIN |
| `PATCH` | `/api/users/{id}/password` | ADMIN |
| `POST` | `/api/documents` | any signed-in user |
| `GET` | `/api/documents` | scoped by role |
| `GET` | `/api/documents/{id}` | owner, manager or admin |
| `GET` | `/api/documents/{id}/download` | as above |
| `GET` | `/api/documents/{id}/versions` | as above |
| `POST` | `/api/documents/{id}/versions` | owner or admin, when editable |
| `POST` | `/api/documents/{id}/versions/{n}/restore` | owner or admin, when editable |
| `GET` | `/api/documents/{id}/compare?from=&to=` | owner, manager or admin |
| `PUT` | `/api/documents/{id}` | owner or admin |
| `PATCH` | `/api/documents/{id}/archive` | owner or admin |
| `POST` | `/api/approvals` | document owner |
| `GET` | `/api/approvals` | scoped by role |
| `POST` | `/api/approvals/{id}/approve` | assigned reviewer or admin |
| `POST` | `/api/approvals/{id}/reject` | assigned reviewer or admin |
| `GET` | `/api/notifications` | your own only |
| `PATCH` | `/api/notifications/{id}/read` | your own only |
| `GET` | `/api/audit-logs` | ADMIN |

Full request and response shapes are in **[docs/api/README.md](docs/api/README.md)**.

---

## Testing

```powershell
cd backend
```

```powershell
.\mvnw.cmd test
```

**135 tests.** They need no MySQL, no running server and no environment
variables: the test profile uses in-memory H2 in MySQL mode with a throwaway
signing key.

The integration tests run the **real security filter chain** — tokens are
minted, filters execute, `@PreAuthorize` evaluates and the real error handlers
respond. They assert on status codes, so a rule that stops being enforced fails
a test rather than quietly passing.

Both branches of every access rule are covered: the role that is allowed, and
the role that is refused.

---

## Project layout

```
backend/          Spring Boot API
  src/main/java/com/proofly/
    config/         security, CORS-free dev setup, admin bootstrap
    controller/     REST endpoints
    service/        business rules and authorization
    repository/     Spring Data JPA
    entity/         JPA entities and enums
    dto/            request and response records
    diff/           the line comparison algorithm
    security/       JWT filter, entry point, access denied handler
    exception/      global handlers
  src/main/resources/db/migration/   Flyway migrations
  src/test/java/                     135 tests

frontend/         React + Vite SPA
  src/
    components/     layout, documents, approvals, users
    pages/          one folder per screen
    services/       API client and typed service modules
    context/        auth state
    styles/         the single stylesheet

storage/documents/  uploaded files (git-ignored)
docs/               setup, deployment and API documentation
```

---

## Known limitations

Stated plainly, because a portfolio project that claims to be finished is less
convincing than one that knows where it stands.

- **No upload content sniffing.** The extension allow-list and forced
  attachment download are the defence; a `.txt` file containing arbitrary bytes
  is accepted. Real validation means a content-detection library.
- **Password changes do not invalidate existing sessions.** The token subject
  is the user's email, not a password hash, so tokens issued before a reset
  keep working until they expire. A token-version column would close it.
- **Tokens are stored in `localStorage`**, which is readable by any script on
  the page. The fix is an httpOnly cookie plus CSRF handling.
- **No rate limiting on sign-in.** Failed attempts are audited but not
  throttled, so nothing slows a brute-force attempt.
- **No CORS configuration.** Development works because Vite proxies `/api` to
  the backend, so the browser sees one origin. A deployment that splits the
  two needs an explicit policy — see [docs/DEPLOYMENT.md](docs/DEPLOYMENT.md).
- **Local disk storage only.** Fine for one server, not for several.
- **Comparison is text-only.** PDFs and Office files are compared on metadata;
  extracting their text means a parser dependency.

---

## Documentation

| | |
|---|---|
| **[docs/SETUP.md](docs/SETUP.md)** | Getting it running, step by step, with troubleshooting |
| **[docs/DEMO.md](docs/DEMO.md)** | Demo script and the questions to expect about the design |
| **[docs/DEPLOYMENT.md](docs/DEPLOYMENT.md)** | What must change before this faces the internet |
| **[docs/api/README.md](docs/api/README.md)** | Endpoint reference |
| **[docs/HOSTING.md](docs/HOSTING.md)** | Deploying to a free host, and what that costs you |
| **[docs/ARCHITECTURE.md](docs/ARCHITECTURE.md)** | Architectural notes and the traps already hit |
