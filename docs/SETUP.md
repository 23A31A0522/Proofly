# Setup

Getting Proofly running on a development machine. Written for **Windows 11
with PowerShell**, which is the environment the project is developed and
demonstrated on.

Open PowerShell, not Command Prompt — the commands below use PowerShell
syntax throughout. Press <kbd>Win</kbd>, type `powershell`, and open
**Windows PowerShell**. Administrator rights are only needed for installing
the prerequisites in step 1.

## 1. Prerequisites

| | Version | Check |
|---|---|---|
| Java | 21 | `java -version` |
| Node | 20 or newer | `node -v` |
| MySQL | 8.0+ | `mysql --version` |

Maven is **not** required — the repository ships the Maven wrapper
(`mvnw.cmd`), which downloads the right version itself.

In an **Administrator** PowerShell:

```powershell
winget install EclipseAdoptium.Temurin.21.JDK OpenJS.NodeJS.LTS Oracle.MySQL
```

Close and reopen PowerShell afterwards so the new `PATH` takes effect, then
run the three checks above. If `java -version` reports something older than
21, another JDK is earlier on your `PATH`; see Troubleshooting.

If `mysql --version` is not found, MySQL installed but did not add itself to
`PATH`. Add it for this session with:

```powershell
$env:Path += ";C:\Program Files\MySQL\MySQL Server 8.0\bin"
```

## 2. Create the database

Proofly creates its own tables, but not its own database.

```powershell
mysql -u root -p -e "CREATE DATABASE proofly_db CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;"
```

`utf8mb4` matters: the default `utf8` in older MySQL is three-byte and cannot
store emoji or many scripts, which would reject perfectly ordinary document
titles.

## 3. Configure the backend

Configuration comes from the environment, never from a committed file. Nothing
in this repository contains a password.

```powershell
cd backend
```

**The signing key for JWTs.** It must be Base64 and at least 32 bytes once
decoded, so a plain passphrase will not do. Windows has no `openssl`, so this
uses .NET, which is built in:

```powershell
$rng = [System.Security.Cryptography.RandomNumberGenerator]::Create(); $bytes = New-Object byte[] 48; $rng.GetBytes($bytes); $env:JWT_SECRET = [Convert]::ToBase64String($bytes)
```

**Your MySQL password**, typed at a prompt so it stays off the screen and out
of your PowerShell history:

```powershell
$secure = Read-Host "MySQL password" -AsSecureString; $env:DB_PASSWORD = [System.Net.NetworkCredential]::new("", $secure).Password
```

**The first administrator**, created on first start:

```powershell
$env:PROOFLY_ADMIN_EMAIL = "you@example.com"
```

```powershell
$env:PROOFLY_ADMIN_NAME = "Your Name"
```

```powershell
$secure = Read-Host "First admin password" -AsSecureString; $env:PROOFLY_ADMIN_PASSWORD = [System.Net.NetworkCredential]::new("", $secure).Password
```

`backend/.env.example` lists every variable the application reads.

> These variables live only in the PowerShell window you typed them in. A new
> window, or a restart, needs them again — which is exactly how the
> credentials stay out of the repository.

To confirm they are set without printing the values:

```powershell
"JWT_SECRET $($env:JWT_SECRET.Length) chars, DB_PASSWORD $($env:DB_PASSWORD.Length) chars"
```

Zero means unset, and the backend will refuse to start.

## 4. Start the backend

In the same window, from `backend`:

```powershell
.\mvnw.cmd spring-boot:run
```

The leading `.\` is required — PowerShell does not run programs from the
current directory without it.

On first start Flyway's five migrations create all six tables, and the
bootstrap creates your administrator. You should see, among the startup logs:

```
Migrating schema `proofly_db` to version "1 - create users table"
...
Created bootstrap administrator: you@example.com
```

The API is on <http://localhost:8080>. Leave this window running.

## 5. Start the frontend

In a **second** PowerShell window, from the project root:

```powershell
cd frontend
```

```powershell
npm install
```

```powershell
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

```powershell
cd backend
```

```powershell
.\mvnw.cmd test
```

**No MySQL, no running server and no environment variables.** The test
classpath shadows the main configuration with H2 in MySQL mode and a throwaway
signing key, so the suite is self-contained — a fresh clone can run it
immediately. All 135 should pass.

Narrowing down:

```powershell
.\mvnw.cmd test -Dtest=JwtServiceTest
```

```powershell
.\mvnw.cmd test "-Dtest=JwtServiceTest#validTokenIsAccepted"
```

The quotes on the second one matter in PowerShell: `#` starts a comment, so
without them everything from `#` onwards is silently discarded and the whole
class runs instead of the one method.

Frontend:

```powershell
cd frontend
```

```powershell
npm run build
```

The TypeScript check is part of the build, so a build failure may be a type
error rather than a bundling one.

```powershell
npm run lint
```

---

## Troubleshooting

### `Could not resolve placeholder 'DB_PASSWORD'`

The variable is not set in the window you ran `.\mvnw.cmd` from. Environment
variables do not cross PowerShell windows. Re-run step 3 in that window.

### `java -version` reports the wrong version

Another JDK is earlier on your `PATH`. Check which one is being used:

```powershell
(Get-Command java).Source
```

Point this window at Java 21 explicitly:

```powershell
$env:JAVA_HOME = "C:\Program Files\Eclipse Adoptium\jdk-21.0.5.11-hotspot"; $env:Path = "$env:JAVA_HOME\bin;$env:Path"
```

Adjust the path to match what is actually in `C:\Program Files\Eclipse Adoptium`.

### `Access denied for user 'root'@'localhost'`

`DB_PASSWORD` does not match your MySQL password. It is unset or wrong:

```powershell
"DB_PASSWORD is $($env:DB_PASSWORD.Length) characters"
```

Zero means unset. Confirm the password itself works:

```powershell
mysql -u root -p -e "SELECT 1;"
```

### `The specified key byte array is ... bits which is not secure enough`

`JWT_SECRET` decodes to fewer than 32 bytes. It must be **Base64** — a plain
passphrase will not do. Re-run the key generation line in step 3.

### `mvnw.cmd is not recognized`

Either you are not in the `backend` directory, or you omitted the leading
`.\`. PowerShell will not run a program from the current directory without it.

### `Schema-validation: missing table [documents]`

Flyway did not run. Usually the migrations failed earlier in the log, or the
app is pointed at a different database than the one you migrated. Read upwards
from the error for the first Flyway line.

### Flyway reports a checksum mismatch

A migration that has already run was edited. Migrations are immutable once
applied — write a new `V{n}__*.sql` instead. In development you can start over:

```powershell
mysql -u root -p -e "DROP DATABASE proofly_db; CREATE DATABASE proofly_db CHARACTER SET utf8mb4;"
```

### The frontend loads but every request fails

The backend is not running, or not on 8080. Check:

```powershell
curl.exe -s -X POST http://localhost:8080/api/auth/login -H "Content-Type: application/json" -d "{}"
```

Use `curl.exe`, with the extension. Plain `curl` in PowerShell is an alias for
`Invoke-WebRequest`, which takes different arguments and treats a 400 as a
terminating error.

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
to a running JVM. Stop the process (<kbd>Ctrl</kbd>+<kbd>C</kbd>) and start it
again.

### Uploads fail with a 400

The extension is not on the allow-list, or the file is over 10 MB. Both limits
are in `application.properties` (`proofly.storage.*`).

---

## Locked out of the administrator account

Every administrative path needs an administrator who can already sign in, so a
lost admin password cannot be fixed from inside the application.

Stop the backend (<kbd>Ctrl</kbd>+<kbd>C</kbd>), then in the `backend`
directory:

```powershell
$env:PROOFLY_ADMIN_RESET = "true"
```

```powershell
$env:PROOFLY_ADMIN_EMAIL = "the-locked-out@address.example"
```

```powershell
$secure = Read-Host "New password" -AsSecureString; $env:PROOFLY_ADMIN_PASSWORD = [System.Net.NetworkCredential]::new("", $secure).Password
```

```powershell
.\mvnw.cmd spring-boot:run
```

On start you will see a loud warning and the account is reset to an active
administrator. The password is never written to the log.

**Then unset it**, or every subsequent restart resets the password again:

```powershell
Remove-Item Env:\PROOFLY_ADMIN_RESET
```

This only resets an account that already exists — it will not create one, and
it does nothing without both the email and the password.
