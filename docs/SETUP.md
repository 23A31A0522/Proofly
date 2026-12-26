# Setup

Getting Proofly running on a development machine. Written for macOS; the
commands are the same on Linux apart from installing the prerequisites.

## 1. Prerequisites

| | Version | Check |
|---|---|---|
| Java | 21 | `java -version` |
| Node | 20 or newer | `node -v` |
| MySQL | 8.0+ | `mysql --version` |

Maven is **not** required — the repository ships the Maven wrapper (`./mvnw`),
which downloads the right version itself.

```bash
brew install openjdk@21 node mysql
brew services start mysql
```

## 2. Create the database

Proofly creates its own tables, but not its own database.

```bash
mysql -u root -p -e "CREATE DATABASE proofly_db CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;"
```

`utf8mb4` matters: the default `utf8` in older MySQL is three-byte and cannot
store emoji or many scripts, which would reject perfectly ordinary document
titles.

## 3. Configure the backend

Configuration comes from the environment, never from a committed file. Nothing
in this repository contains a password.

```bash
cd backend

# Signing key for JWTs. Must be Base64 and at least 32 bytes once decoded.
export JWT_SECRET="$(openssl rand -base64 48)"

# Your MySQL password, typed at a prompt rather than into shell history.
read -rs "DB_PASSWORD?MySQL password: " && export DB_PASSWORD

# The first administrator, created on first start.
export PROOFLY_ADMIN_EMAIL="you@example.com"
export PROOFLY_ADMIN_NAME="Your Name"
read -rs "PROOFLY_ADMIN_PASSWORD?First admin password: " && export PROOFLY_ADMIN_PASSWORD
```

`read -rs` keeps the value out of your shell history and off your screen. On
bash, use `read -rsp "MySQL password: " DB_PASSWORD` instead — the prompt
syntax differs from zsh.

`backend/.env.example` lists every variable the application reads.

> These exports live only in the shell you typed them in. A new terminal, or a
> restart, needs them again — which is exactly how the credentials stay out of
> the repository.

## 4. Start the backend

```bash
./mvnw spring-boot:run
```

On first start Flyway's five migrations create all six tables, and the
bootstrap creates your administrator. You should see, among the startup logs:

```
Migrating schema `proofly_db` to version "1 - create users table"
...
Created bootstrap administrator: you@example.com
```

The API is on <http://localhost:8080>.

## 5. Start the frontend

In a second terminal:

```bash
cd frontend
npm install
npm run dev
```

Open <http://localhost:5173> and sign in with the admin credentials from step 3.

The dev server proxies `/api` to port 8080, so the browser sees a single origin
and no CORS configuration is needed locally.

## 6. Check it works

Upload a `.txt` file, add a second version with different content, then use
**Compare** on the detail page. You should see a line-by-line diff. That one
path exercises storage, versioning and the diff engine together.

---

## Running the tests

```bash
cd backend && ./mvnw test
```

**No MySQL, no running server and no environment variables.** The test
classpath shadows the main configuration with H2 in MySQL mode and a throwaway
signing key, so the suite is self-contained — a fresh clone can run it
immediately.

Narrowing down:

```bash
./mvnw test -Dtest=JwtServiceTest
./mvnw test -Dtest=JwtServiceTest#validTokenIsAccepted
```

Frontend:

```bash
cd frontend && npm run build   # the TypeScript check is part of the build
npm run lint
```

---

## Troubleshooting

### `Could not resolve placeholder 'DB_PASSWORD'`

The variable is not exported in the shell you ran `./mvnw` from. Exports do not
cross terminal windows. Re-run step 3 in that terminal.

### `Access denied for user 'root'@'localhost'`

`DB_PASSWORD` does not match your MySQL password. It is unset or wrong:

```bash
echo "DB_PASSWORD is ${#DB_PASSWORD} characters"   # 0 means unset
mysql -u root -p -e "SELECT 1;"                    # confirm the password itself
```

### `The specified key byte array is ... bits which is not secure enough`

`JWT_SECRET` decodes to fewer than 32 bytes. It must be **Base64** — a plain
passphrase will not do. Generate one with the `openssl` line in step 3.

### `Schema-validation: missing table [documents]`

Flyway did not run. Usually the migrations failed earlier in the log, or the
app is pointed at a different database than the one you migrated. Read upwards
from the error for the first Flyway line.

### Flyway reports a checksum mismatch

A migration that has already run was edited. Migrations are immutable once
applied — write a new `V{n}__*.sql` instead. In development you can start over:

```bash
mysql -u root -p -e "DROP DATABASE proofly_db; CREATE DATABASE proofly_db CHARACTER SET utf8mb4;"
```

### The frontend loads but every request fails

The backend is not running, or not on 8080. Check:

```bash
curl -s -X POST http://localhost:8080/api/auth/login \
  -H 'Content-Type: application/json' -d '{}'
```

A `400` listing the blank fields is the healthy answer — the endpoint, the JSON
parsing and the validation handler all work. Connection refused means the
backend is down.

Do not test this with a plain `GET`: the auth endpoints are opened for `POST`
only, so a `GET` returns 401 and tells you nothing.

### Signed in, then bounced back to the login screen

Tokens last 15 minutes. This is expected after a pause; sign in again. If it
happens immediately, the backend has restarted with a different `JWT_SECRET`,
which invalidates every token it previously issued.

### A new Maven dependency seems to do nothing

`spring-boot-devtools` restarts the context on recompile, but cannot add jars
to a running JVM. Stop the process and start it again.

### Uploads fail with a 400

The extension is not on the allow-list, or the file is over 10 MB. Both limits
are in `application.properties` (`proofly.storage.*`).

---

## Locked out of the administrator account

Every administrative path needs an administrator who can already sign in, so a
lost admin password cannot be fixed from inside the application.

Stop the backend, then:

```bash
export PROOFLY_ADMIN_RESET=true
export PROOFLY_ADMIN_EMAIL="the-locked-out@address.example"
read -rs "PROOFLY_ADMIN_PASSWORD?New password: " && export PROOFLY_ADMIN_PASSWORD
./mvnw spring-boot:run
```

On start you will see a loud warning and the account is reset to an active
administrator. The password is never written to the log.

**Then unset it**, or every subsequent restart resets the password again:

```bash
unset PROOFLY_ADMIN_RESET
```

This only resets an account that already exists — it will not create one, and
it does nothing without both the email and the password.
