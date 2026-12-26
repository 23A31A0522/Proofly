# Architecture notes

How Proofly is put together, and why. This covers the decisions that are not
obvious from reading the code: the Spring Boot 4 behaviour that caused real
bugs, the rules each layer relies on, and the design constraints that keep the
interface coherent.

Kept alongside the code so it stays current. User-facing documentation lives
in the [README](../README.md) and the rest of `docs/`.

## Project

Proofly — document version control and approval system. Spring Boot 4 REST API (`backend/`) plus a React + Vite frontend (`frontend/`).

User-facing documentation lives in `README.md` and `docs/` (SETUP, DEPLOYMENT, api). This file is the working notes; keep the two in step when behaviour changes.

## Commands

### Frontend (`frontend/`)

```powershell
npm install
npm run dev      # Vite on 5173, proxying /api to the backend on 8080
npm run build    # tsc -b && vite build -- the typecheck is part of the build
npm run lint     # oxlint
```

The backend must be running for anything beyond the login screen to work.

### Backend

All backend commands run from `backend/`.

```powershell
.\mvnw.cmd test                                 # full suite (135), uses H2 — no MySQL, no env vars
.\mvnw.cmd test -Dtest=JwtServiceTest           # one test class
.\mvnw.cmd test "-Dtest=JwtServiceTest#validTokenIsAccepted"   # one method — quotes required, # is a comment
.\mvnw.cmd compile
.\mvnw.cmd spring-boot:run                      # needs JWT_SECRET and DB_PASSWORD set
```

The app will not start without these in the environment:

```powershell
$rng = [System.Security.Cryptography.RandomNumberGenerator]::Create(); $bytes = New-Object byte[] 48; $rng.GetBytes($bytes); $env:JWT_SECRET = [Convert]::ToBase64String($bytes)
$secure = Read-Host "MySQL password" -AsSecureString; $env:DB_PASSWORD = [System.Net.NetworkCredential]::new("", $secure).Password
```

**This is a Windows project.** Commands are PowerShell; there is no `openssl`,
`export` or `read -rs`. `.\mvnw.cmd`, not `./mvnw` — and the leading `.\` is
required, since PowerShell will not run a program from the current directory
without it. In a `-Dtest=Class#method` argument the `#` starts a PowerShell
comment, so the whole argument must be quoted or the method filter is silently
dropped and the entire class runs.

Optional, creates the first admin when no ADMIN row exists:
`PROOFLY_ADMIN_EMAIL`, `PROOFLY_ADMIN_PASSWORD`, `PROOFLY_ADMIN_NAME`.

`spring-boot-devtools` is active: recompiling triggers a context restart, which re-runs Flyway. **A new Maven dependency needs a full restart** — devtools cannot add jars to a running JVM, and the symptom is the new library appearing to do nothing.

## Spring Boot 4 differences that have already caused bugs

Boot 4 modularized auto-configuration. A library on the classpath is **not** enough — the matching `spring-boot-*` module must also be present, or the feature silently does nothing.

| Expectation (Boot 3) | Reality here (Boot 4) |
|---|---|
| `com.fasterxml.jackson.*` | **`tools.jackson.*`** (Jackson 3). The `com.fasterxml` jars are only a runtime transitive of `jjwt-jackson` and are not on the compile classpath. |
| `flyway-core` is enough | Also needs **`org.springframework.boot:spring-boot-flyway`**, or migrations never run and Hibernate fails with `missing table`. |
| `org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc` | **`org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc`** |
| `spring-boot-starter-web` | `spring-boot-starter-webmvc` |

Before assuming an API exists, check the actual jar:
`unzip -l ~/.m2/repository/.../<artifact>.jar | grep ClassName`

## Design language

Apple × Nothing, and the rules are what keep it coherent — read `frontend/src/styles/index.css`, which is the single source of styling (no CSS framework, no component library).

- **Monochrome.** The palette is a grey ramp. Colour carries meaning, never decoration.
- **One accent** (`--accent`, red). It marks what is *live* — the active nav dot, pending-approval status — and nothing else. Resist spending it elsewhere.
- **Status is a dot, not a wash.** Badges are outlined with a coloured dot, so a dense table stays calm.
- **Dot-matrix micro-labels.** Column heads, field labels and metadata are monospaced, uppercase and widely tracked. Body copy never is.
- **One easing curve** (`--ease`) and three durations (`--fast`/`--base`/`--slow`). Nothing overshoots or bounces, and nothing travels more than a few pixels.
- **Hairlines over shadows.** Structure comes from 1px borders; shadow is reserved for things that float.
- Dark mode is a token swap under `prefers-color-scheme`. The dot grid needs its own opacity there — the same dots read much stronger on a dark field.
- `prefers-reduced-motion` disables all of it.
- **The diff is the one exception**: `--add` / `--del` are a second and third colour, because added versus removed is meaning, not decoration. Both are also marked with a gutter glyph and a left rule, so colour is never the only signal. Used nowhere outside `DiffView`.
- `.app-user` sets `white-space: nowrap` so the header does not wrap at narrow widths, and that **inherits into anything rendered inside it** — the notification panel had to reset it or messages would not wrap. Watch for this with any future popover in the header.
- Never make a `<td>` a flex container — it drops the cell's table role and the browser's fix-up mis-draws the border. Right-align and space the children instead.
- The real class names are `.filters` and `.pager` — not `.filter-bar` or `.pagination`. Getting these wrong fails silently: the markup renders unstyled rather than erroring.
- Role badges reuse `.status-badge`, whose dot is drawn with `currentColor`. Set `color` to change it; a custom property does nothing.
- A `title` attribute on a button becomes its **accessible name**, overriding the visible label. Use `aria-describedby` with visible helper text instead.

## Frontend

React 19 + Vite 8 + TypeScript, in the folder layout the original skeleton defined (`services/`, `context/`, `routes/`, `pages/<Name>/`). Only one runtime dependency beyond React: `react-router-dom`. Requests use `fetch` through `services/apiClient.ts` rather than a HTTP library.

- **The dev server proxies `/api` to `localhost:8080`**, so the browser sees one origin. This is why the backend needs no CORS configuration locally. A deployment must either serve both behind one host or add an explicit CORS policy.
- **Downloads cannot be plain links.** The endpoint needs the `Authorization` header and a browser navigation sends none, so `documentService.download` fetches the bytes with the header, makes an object URL and clicks a synthetic anchor, reading the filename from `Content-Disposition`.
- **The token lives in `localStorage`** — it survives reload but is readable by any script on the page. The fix that actually closes that is an httpOnly cookie, which needs CSRF handling server-side.
- **A stored token is not a session.** On boot the app calls `/api/users/me` and stays in a loading state until it answers; anything else bounces a signed-in user to the login page on refresh.
- **Any 401 from any request logs the user out**, via the `onUnauthorized` listener. Login is exempt (`skipAuthRedirect`), since a wrong password is a 401 but not an expired session.
- **After login the app fetches `/me` rather than trusting the login response for the role.** The UI must never be the source of truth for authorization.
- `ProtectedRoute` hides UI; it secures nothing. Every rule is enforced server-side as well.
- `tsconfig.app.json` sets `erasableSyntaxOnly`, which **forbids constructor parameter properties** — declare and assign fields explicitly. `verbatimModuleSyntax` requires `import type` for type-only imports.

## Architecture

### Authentication

Stateless JWT. There is **no** `UserDetailsService` and no `AuthenticationManager` in the login path — `UserDetailsServiceAutoConfiguration` is explicitly excluded in `ProoflyBackendApplication` to stop Boot creating a default in-memory `user` account.

Request flow: `JwtAuthenticationFilter` reads the Bearer token, loads the `User` entity, checks `isActive()`, and puts **the `User` entity itself** in as the principal. Controllers therefore use `@AuthenticationPrincipal User user` and get a real entity, not a `UserDetails`.

`AuthService.login` verifies the BCrypt hash directly and refuses deactivated accounts.

**The JWT subject is the user's email.** Changing a user's email therefore invalidates every token already issued to them — including, if an admin renames themselves, their own current session. Worth knowing before adding an email-change feature to the UI.

Three pieces must stay in place or status codes break:
- `JwtAuthenticationEntryPoint` → 401. Without it, Boot falls back to `Http403ForbiddenEntryPoint` and **every** unauthenticated request returns 403.
- `JwtAccessDeniedHandler` → 403 for authenticated-but-unauthorized.
- `/error` is `permitAll`. Boot forwards unhandled errors to `/error` on an ERROR dispatch that `OncePerRequestFilter` skips by default, leaving an empty SecurityContext — so a plain 404 surfaces as a confusing 403 if `/error` is protected.

`FilterRegistrationBean(setEnabled(false))` stops Boot registering the `@Component` filter a second time outside the security chain. Leave it.

### Authorization

Two independent layers:
- `@PreAuthorize("hasRole('ADMIN')")` on admin endpoints. Requires `@EnableMethodSecurity` on `SecurityConfig` — **without it these annotations are silently ignored and the endpoints are open.**
- Ownership checks inside services (`requireViewAccess` / `requireEditAccess` in `DocumentService`).

Convention: a caller who may not see a row gets **404, not 403**, so ids are not enumerable.

Role rules: ADMIN manages users and may edit any document. MANAGER reads all documents for review but **cannot edit** them. EMPLOYEE sees only its own.

Registration always creates `EMPLOYEE` — never make it role-selectable, that is the self-promotion hole. Admins are made by another admin or by `AdminBootstrap`.

**Password reset** (`PATCH /api/users/{id}/password`) is administrative: admin-only, no current-password field, audited as `USER_PASSWORD_RESET`, and the new value is never echoed or logged. It does **not** invalidate existing sessions — the JWT subject is the email, not a password hash, so tokens already issued keep working until they expire. Closing that needs a token-version column bumped on every credential change; do that before relying on a reset to lock out a compromised account.

**Break-glass recovery.** Every admin path needs an admin to already be reachable, so a lost admin password is otherwise unrecoverable without hand-editing the database. `PROOFLY_ADMIN_RESET=true`, with `PROOFLY_ADMIN_EMAIL` and `PROOFLY_ADMIN_PASSWORD`, resets that account on the next start and restores it to an active ADMIN. Off by default, creates nothing, logs loudly, and the flag alone does nothing without both credentials. Unset it afterwards or every restart resets the password again.

### Documents and versions

A `Document` holds identity, ownership, status and `currentVersionNo`. Content lives in `DocumentVersion` rows.

- Even the first upload creates version 1; there is no document without a version.
- Every `DocumentVersion` column is `updatable=false`, enforcing append-only history at the mapping layer.
- **Restore appends, it does not rewind.** Restoring v1 while v3 is current creates v4 with v1's bytes; v1–v3 stay readable. The file is copied so each version owns its own file on disk.
- Content may only change while status is `DRAFT` or `REJECTED` — otherwise 409. An approver must be able to trust that the approved bytes are still there.
- Archive instead of delete.

### Approvals

An `Approval` points at the exact `DocumentVersion` submitted, not merely the document, so a decision is always traceable to the bytes the reviewer saw.

- Submitting moves the document to `PENDING_APPROVAL`, which the status rule above freezes — the content cannot shift mid-review.
- Rejection sets the document to `REJECTED`, which is editable again, so the owner revises and resubmits. Approval leaves it frozen.
- Only the assigned reviewer, or an admin as fallback, may decide; a rejection must carry comments. A reviewer must be a MANAGER or ADMIN and may not be the requester.
- One pending request per document at a time (409).
- `GET /api/users/reviewers` is the one user endpoint open to **any** signed-in user. An employee cannot submit for review without knowing who can review, and the rest of `/api/users` is admin-only. It returns `ReviewerResponse` — id, name and role, no email — and active MANAGER/ADMIN rows only. Keep it that narrow.
- Decided rows are never rewritten. The table *is* the approval history.

### Version comparison

`LineDiff` (package `com.proofly.diff`) is a hand-written longest-common-subsequence line diff — no diff dependency. Two concessions that matter on real files:

- The common prefix and suffix are trimmed before the LCS runs, so a one-line edit in a 50,000-line file does not build a table over the whole thing.
- The LCS table is O(n×m), so after trimming, a differing region wider than `proofly.diff.max-lines` is **declined** rather than attempted.

`DocumentService.compare` returns three independent booleans, because three different things can be true: `identical` (checksums match — settled without reading either file), `comparable` (the content is text at all), and `completed` (the diff actually ran). When a diff did not run, `note` says why — never an empty line list that would read as "no changes".

Binary types (PDF, Office, images) are compared on metadata only. Extracting their text would mean a parser dependency.

### Error responses

`GlobalExceptionHandler` builds the body for `ResponseStatusException` itself.
It must keep doing so. Spring Boot only copies the exception's reason into the
response when `server.error.include-message` is set, and nothing in this
project sets it — **`spring-boot-devtools` was**, as one of its development
defaults. Every service-level message ("Document not found", "already
archived") was therefore present on a developer's machine and would have been
missing in production, where devtools is not on the classpath. Under MockMvc
the body was empty entirely, since no ERROR dispatch runs.

No test caught it because no test asserted on `$.message`;
`ErrorContractIntegrationTest` now does. `server.error.include-stacktrace=never`
is also set explicitly, because devtools flips that one to `always` and leaks
internal class names into responses.

The rule: never rely on Boot's default error attributes for anything the UI
shows. Devtools changes them, so development lies to you.

### Documents, archiving and review

Archiving and reviewing are two ways to end a document's life and must stay
aware of each other:

- A `PENDING_APPROVAL` document **cannot** be archived (409). Otherwise the
  reviewer keeps a pending request for a retired document.
- A decision on an `ARCHIVED` document is refused (409). Without it, approving
  a stale queue entry moved the document from ARCHIVED back to APPROVED —
  someone else silently undoing the archive.

### Audit trail

`AuditService` is the only writer; `AuditLogController` is read-only and ADMIN-only. There is no update or delete path anywhere, and `audit_logs` has **no foreign keys** so the trail outlives the rows it describes.

- The actor's email and role are **snapshotted** at the time of the event. A later rename or demotion must not rewrite history.
- That snapshot has to be filled in on **both** write paths. `recordIndependently` originally hardcoded the role to `null`, so every sign-in and every download recorded who but not what they were — the one event where the role matters most for spotting misuse. Pass `user.getRole()` at every call site. A null role is correct only when there is genuinely no account behind the event: a sign-in attempt for an address that does not exist.
- `record(...)` joins the caller's transaction, so a rolled-back action takes its audit row with it rather than claiming something happened that did not.
- `recordIndependently(...)` uses `REQUIRES_NEW` for events that must survive a failed request — a failed login (the request ends 401) and downloads (the read runs `readOnly`, which cannot write).
- `AuditAction` values are stored as strings. Add new constants; never rename or remove old ones, or existing history is orphaned.
- `ipAddress` is the proxy's address behind a reverse proxy until `server.forward-headers-strategy` is set.

### Notifications

Raised by the approval flow only: the assigned reviewer on submission, the
requester on a decision. `NotificationService.notify` uses `REQUIRED`, joining
the caller's transaction, so a rolled-back approval cannot leave behind a
notification about something that never happened — the opposite choice from
`AuditService.recordIndependently`, and for the opposite reason.

- Self-notification is skipped. An admin deciding their own request is not told what they just did.
- `read_at` is nullable rather than a boolean: NULL is unread, a value records *when*. Re-reading keeps the first timestamp.
- Personal, not administrable. Every endpoint acts on the caller's own rows and takes no user id; another user's notification id resolves to **404**, admins included. Oversight belongs in the audit log, not here.
- Unlike `audit_logs` this table **is** foreign-keyed to users and cascades — an audit row must outlive its actor, an unread marker is worthless without one.
- Both `NotificationService` and `AuditService` **truncate** their text. Callers fold a rejection's comments (up to 1000 chars) into a message, and an overflowing insert would take the whole approval down with it. The audit side was a real bug, found by the notification tests.
- The header badge polls once a minute. A WebSocket would mean session handling and reconnects for a counter that can be a minute stale without harm.

### File storage

`FileStorageService` owns every filesystem rule. Do not read or write `storage/documents/` from anywhere else.

- The uploaded filename is **never** a path. Files are written as `UUID.ext`; the original name is display metadata only.
- The extension allow-list is the real gate. `MultipartFile.getContentType()` is client-supplied and is not trusted; the download `Content-Type` is derived from the stored extension.
- Downloads are always `Content-Disposition: attachment` with `nosniff`.
- SHA-256 per version.

A file must exist before the version row referencing it can be saved, so `store()` and `copyStoredFile()` register a `TransactionSynchronization` that deletes the file if the transaction does not commit. Outside a transaction nothing can roll back and the file is kept. `FileStorageRollbackTest` covers all three cases.

### Schema

Flyway owns the schema; `spring.jpa.hibernate.ddl-auto=validate`. Never change a table by editing an entity alone — add a `V{n}__*.sql` migration, or startup fails with a validation error.

Migrations are exercised by the test suite (H2 in MySQL mode), so keep SQL portable between MySQL 8.4 and H2. `CREATE INDEX IF NOT EXISTS` is **not** valid MySQL; declare indexes in `CREATE TABLE` or as plain `CREATE INDEX` in a migration that only ever runs once.

## Tests

`src/test/resources/application.properties` shadows the main config on the test classpath, so the suite uses H2 and a throwaway `JWT_SECRET`. Uploads go to `${java.io.tmpdir}/proofly-test-storage`.

Integration tests run the real filter chain: they seed users via `UserRepository`, mint tokens with `JwtService`, and assert on status codes. Both role branches of any new rule should be covered — the permitted one and the refused one.

## Roadmap position

Done: the whole backend — auth, RBAC, user management, document upload/download/list, version history, restore, comparison, approval workflow, audit logs, notifications.
Frontend: auth, the document list, the document detail page (version history, comparison view, new version, restore, archive), approvals (submit for review, the reviewer queue, approve/reject) and the notification bell.
Admin: the users screen (create, edit, role, activate/deactivate, password reset) and the audit log viewer with action, entity and date filters.
Documentation: README, setup guide, deployment guide, API reference, screenshots.
All fifteen phases are complete.

The whole approval cycle has been exercised in a browser: submit, reject with
comments, revise, resubmit, approve.
