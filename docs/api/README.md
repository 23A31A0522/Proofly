# API reference

Base URL `http://localhost:8080`. Everything is under `/api`.

All endpoints except `/api/auth/**` require:

```
Authorization: Bearer <token>
```

Requests and responses are JSON, except uploads (`multipart/form-data`) and
downloads (the file itself).

## Status codes

| | |
|---|---|
| `400` | Validation failed. The body carries `fieldErrors`. |
| `401` | No token, an expired or invalid token, or a deactivated account. |
| `403` | Signed in, but the role is not permitted. |
| `404` | Not found — **or** found but not visible to you. |
| `409` | The action conflicts with current state (editing a frozen document, deciding a decided approval). |

**404 is deliberately used for "exists but is not yours."** Returning 403 would
confirm the id exists, which lets a caller map out other people's documents by
probing. Do not change this to be more "helpful".

## Errors

Validation failures carry a `fieldErrors` map alongside Boot's standard error
fields:

```json
{
  "timestamp": "2026-12-26T15:02:08.839696",
  "status": 400,
  "error": "Bad Request",
  "message": "Validation failed",
  "path": "/api/auth/login",
  "fieldErrors": { "email": "must not be blank", "password": "must not be blank" }
}
```

Everything else:

```json
{ "message": "Document not found" }
```

---

## Authentication

### `POST /api/auth/register`

Open. **Always creates an EMPLOYEE** — the role is not selectable here, by
design. Only an admin can grant a higher role.

```json
{ "fullName": "Ada Lovelace", "email": "ada@example.com", "password": "at-least-8-chars" }
```

`201` with the created user. Never includes the password.

### `POST /api/auth/login`

```json
{ "email": "ada@example.com", "password": "..." }
```

`200`:

```json
{ "accessToken": "eyJhbGciOi...", "tokenType": "Bearer", "expiresInSeconds": 900, "user": { "...": "" } }
```

`401` for a wrong password *and* for a deactivated account — the response does
not distinguish them, so the endpoint cannot be used to discover which accounts
exist.

Tokens last **15 minutes** and there is no refresh token.

---

## Users

`/api/users` is ADMIN-only apart from the two endpoints marked otherwise.

| Method | Path | Notes |
|---|---|---|
| `GET` | `/api/users/me` | **Any signed-in user.** The authoritative source for the caller's own role. |
| `GET` | `/api/users/reviewers` | **Any signed-in user.** Active MANAGER and ADMIN only; id, name and role — no email. |
| `GET` | `/api/users` | Paged. `?search=&role=&active=&page=&size=` |
| `GET` | `/api/users/{id}` | |
| `POST` | `/api/users` | Role *is* selectable here — this is the admin path. |
| `PUT` | `/api/users/{id}` | Name and email. |
| `PATCH` | `/api/users/{id}/role` | `{ "role": "MANAGER" }` |
| `PATCH` | `/api/users/{id}/status` | `{ "active": false }` |
| `PATCH` | `/api/users/{id}/password` | `{ "newPassword": "..." }` |

`/api/users/reviewers` is the one user endpoint open to everyone, because an
employee cannot submit a document for review without knowing who may review it.
It returns the minimum that makes a choice possible and nothing more.

**A password reset does not end existing sessions.** The token subject is the
email, not a password hash, so tokens issued before the reset keep working
until they expire.

No user response, anywhere, contains a password or a hash.

---

## Documents

| Method | Path | Notes |
|---|---|---|
| `POST` | `/api/documents` | `multipart/form-data`: `file`, `title`, `description`, `changeNote` |
| `GET` | `/api/documents` | `?search=&status=&page=&size=`. Scoped by role. |
| `GET` | `/api/documents/{id}` | |
| `PUT` | `/api/documents/{id}` | Title and description only — never content. |
| `PATCH` | `/api/documents/{id}/archive` | Archive instead of delete. Refused while out for review. |
| `GET` | `/api/documents/{id}/download` | `?version=N` for a specific one; omit it for the current version. |
| `GET` | `/api/documents/{id}/versions` | Newest first. |
| `POST` | `/api/documents/{id}/versions` | `multipart/form-data`: `file`, `changeNote` |
| `POST` | `/api/documents/{id}/versions/{n}/restore` | `?changeNote=` |
| `GET` | `/api/documents/{id}/compare` | `?from=1&to=3` |

**Listing is scoped by role**, not filtered client-side: an EMPLOYEE sees only
their own documents; MANAGER and ADMIN see all.

**Content can only change while the status is `DRAFT` or `REJECTED`.** Adding a
version or restoring one while `PENDING_APPROVAL` or `APPROVED` returns `409` —
an approver must be able to trust that what they approved is still there.

Any version can be downloaded, not only the current one — `?version=2` fetches
version 2's bytes, and a version number that does not exist returns `404`. This
is what makes the history genuinely readable rather than merely listed.

**A document out for review cannot be archived** (`409`). Archiving it would
leave the reviewer holding a request for a retired document, and their decision
would pull it back out of the archive. The review has to conclude first.

**Restoring appends.** Restoring v1 while v3 is current creates v4 holding v1's
content. Nothing is lost and version numbers only ever increase.

Uploads are limited to 10 MB and to an extension allow-list. The content type
the browser sends is not trusted.

### Comparison

```json
{
  "identical": false,
  "comparable": true,
  "completed": true,
  "note": null,
  "linesAdded": 2,
  "linesRemoved": 1,
  "from": { "versionNumber": 1, "...": "" },
  "to":   { "versionNumber": 3, "...": "" },
  "lines": [
    { "type": "UNCHANGED", "fromLine": 1, "toLine": 1, "text": "Introduction" },
    { "type": "REMOVED",   "fromLine": 2, "toLine": null, "text": "old wording" },
    { "type": "ADDED",     "fromLine": null, "toLine": 2, "text": "new wording" }
  ]
}
```

Three **independent** booleans, because three different things can be true:

- `identical` — the checksums match. Settled without reading either file.
- `comparable` — the content is text at all. PDFs and Office files are not.
- `completed` — the diff actually ran. A difference too large to compute within
  the configured bounds is declined rather than attempted.

When `completed` is false, `note` says why, and `lines` is empty. **An empty
`lines` must not be rendered as "no changes"** — check the booleans. Binary
types are compared on metadata only.

---

## Approvals

| Method | Path | Notes |
|---|---|---|
| `POST` | `/api/approvals` | `{ "documentId": 1, "assignedToId": 3, "note": "..." }` |
| `GET` | `/api/approvals` | `?status=&page=&size=`. Scoped by role. |
| `GET` | `/api/approvals/{id}` | |
| `GET` | `/api/approvals/document/{documentId}` | Full history for one document. |
| `POST` | `/api/approvals/{id}/approve` | `{ "comments": "..." }` — optional. |
| `POST` | `/api/approvals/{id}/reject` | `{ "comments": "..." }` — **required.** |

An approval points at the **exact version** submitted, not just the document,
so every decision is traceable to the bytes the reviewer saw.

- The reviewer must be a MANAGER or ADMIN, and cannot be the requester.
- One pending request per document (`409`).
- Only the assigned reviewer, or an admin, may decide (`403`).
- Deciding twice returns `409`. Decided rows are never rewritten.
- Rejecting without comments is refused — the owner needs to know what to fix.
- A document that has been archived can no longer be decided (`409`).

Submitting freezes the document at `PENDING_APPROVAL`. Rejection moves it to
`REJECTED`, which is editable again; approval leaves it frozen.

---

## Notifications

| Method | Path | Notes |
|---|---|---|
| `GET` | `/api/notifications` | `?unreadOnly=true` |
| `GET` | `/api/notifications/unread-count` | `{ "count": 3 }` |
| `PATCH` | `/api/notifications/{id}/read` | |
| `POST` | `/api/notifications/read-all` | `{ "updated": 3 }` |

**Every endpoint acts on the caller's own notifications and takes no user id.**
Another user's notification id returns `404`, admins included — there is no
administrative view of someone's notifications. Oversight belongs in the audit
log.

Raised by the approval flow only: the reviewer on submission, the requester on
a decision. Self-notification is skipped. Marking read records *when*; reading
again keeps the first timestamp.

---

## Audit log

### `GET /api/audit-logs` — ADMIN only

`?action=&actorId=&entityType=&entityId=&from=&to=&page=&size=`, with ISO-8601
timestamps (`2026-01-15T00:00:00`).

`actorId` answers "what did this person do?" and `entityId` answers "what
happened to this document?" — the two questions an audit trail exists for.

Read-only. There is no endpoint to create, edit or delete an entry anywhere in
the application, and the table has no foreign keys, so the trail outlives the
rows it describes.

The actor's email and role are **snapshotted at the time of the event**. A
later rename or role change cannot rewrite history, which is the point.

Actions recorded include sign-ins and failed sign-ins, user administration
(creation, role and status changes, password resets), document uploads,
downloads, updates, version additions, restores and archiving, and approval
submissions and decisions.

`ipAddress` is the proxy's address behind a reverse proxy until
`server.forward-headers-strategy` is configured — see
[DEPLOYMENT.md](../DEPLOYMENT.md).

---

## Checking the API is up

`permitAll` on the auth endpoints is scoped to `POST`, so a `GET` on the login
URL is correctly `401` rather than `405`. To check the application is actually
serving, post an empty body and look for a validation error:

```powershell
curl.exe -s -X POST http://localhost:8080/api/auth/login -H "Content-Type: application/json" -d "{}"
```

A `400` naming the blank fields means the endpoint, the body parsing and the
validation handler are all working.

## Trying it from the command line

Signing in. `Invoke-RestMethod` parses the JSON response itself, so no
external tool is needed to pull the token out:

```powershell
$body = '{"email":"you@example.com","password":"..."}'; $token = (Invoke-RestMethod -Uri http://localhost:8080/api/auth/login -Method Post -ContentType "application/json" -Body $body).accessToken
```

```powershell
curl.exe -s http://localhost:8080/api/users/me -H "Authorization: Bearer $token"
```

Uploading:

```powershell
curl.exe -s -X POST http://localhost:8080/api/documents -H "Authorization: Bearer $token" -F "file=@notes.txt" -F "title=Notes" -F "description=First draft"
```

Throughout, `curl.exe` is deliberate: plain `curl` in PowerShell is an alias
for `Invoke-WebRequest`, which does not understand `-H`, `-F` or `-d` and
treats any 4xx as a terminating error.
