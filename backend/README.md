# Backend

Spring Boot 4 REST API. Base package `com.proofly`.

```powershell
.\mvnw.cmd spring-boot:run   # needs JWT_SECRET and DB_PASSWORD set
.\mvnw.cmd test              # 135 tests, H2 -- no MySQL or env vars needed
.\mvnw.cmd clean package     # runs the tests, then builds the jar
```

Configuration is read from the environment; `.env.example` lists every
variable. Nothing in this folder contains a password.

See [../docs/SETUP.md](../docs/SETUP.md) to get it running,
[../docs/api/README.md](../docs/api/README.md) for the endpoints, and
[../docs/ARCHITECTURE.md](../docs/ARCHITECTURE.md) for the architectural notes.
