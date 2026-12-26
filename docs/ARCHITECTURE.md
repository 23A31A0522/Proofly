# Architecture notes


## Project

Proofly — document version control and approval system. Spring Boot 4 REST API (`backend/`) plus a React frontend (`frontend/`, not yet initialized; no `package.json`).

## Commands

All backend commands run from `backend/`.

```bash
./mvnw test                                   # full suite, uses H2 — no MySQL, no env vars needed
./mvnw test -Dtest=JwtServiceTest             # one test class
./mvnw test -Dtest=JwtServiceTest#validTokenIsAccepted   # one method
./mvnw compile
./mvnw spring-boot:run                        # needs JWT_SECRET and DB_PASSWORD exported
```

The app will not start without these in the environment:

```bash
export JWT_SECRET="$(openssl rand -base64 48)"   # must be Base64, >=32 bytes decoded (HS256)
read -rs "DB_PASSWORD?MySQL password: " && export DB_PASSWORD
```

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

## Architecture

### Authentication

Stateless JWT. There is **no** `UserDetailsService` and no `AuthenticationManager` in the login path — `UserDetailsServiceAutoConfiguration` is explicitly excluded in `ProoflyBackendApplication` to stop Boot creating a default in-memory `user` account.

Request flow: `JwtAuthenticationFilter` reads the Bearer token, loads the `User` entity, checks `isActive()`, and puts **the `User` entity itself** in as the principal. Controllers therefore use `@AuthenticationPrincipal User user` and get a real entity, not a `UserDetails`.

`AuthService.login` verifies the BCrypt hash directly.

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
- Decided rows are never rewritten. The table *is* the approval history.

### File storage

`FileStorageService` owns every filesystem rule. Do not read or write `storage/documents/` from anywhere else.

- The uploaded filename is **never** a path. Files are written as `UUID.ext`; the original name is display metadata only.
- The extension allow-list is the real gate. `MultipartFile.getContentType()` is client-supplied and is not trusted; the download `Content-Type` is derived from the stored extension.
- Downloads are always `Content-Disposition: attachment` with `nosniff`.
- SHA-256 per version.

Known gap: the file is written before the transaction commits, so a rollback leaves an orphan file on disk.

### Schema

Flyway owns the schema; `spring.jpa.hibernate.ddl-auto=validate`. Never change a table by editing an entity alone — add a `V{n}__*.sql` migration, or startup fails with a validation error.

Migrations are exercised by the test suite (H2 in MySQL mode), so keep SQL portable between MySQL 8.4 and H2. `CREATE INDEX IF NOT EXISTS` is **not** valid MySQL; declare indexes in `CREATE TABLE` or as plain `CREATE INDEX` in a migration that only ever runs once.

## Tests

`src/test/resources/application.properties` shadows the main config on the test classpath, so the suite uses H2 and a throwaway `JWT_SECRET`. Uploads go to `${java.io.tmpdir}/proofly-test-storage`.

Integration tests run the real filter chain: they seed users via `UserRepository`, mint tokens with `JwtService`, and assert on status codes. Both role branches of any new rule should be covered — the permitted one and the refused one.

## Roadmap position

Done: auth, RBAC, user management, document upload/download/list, version history, restore, approval workflow.
Remaining: comparison (8), audit logs (10), notifications (11), React frontend (12–13), testing and docs (14–15).
