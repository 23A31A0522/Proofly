# Backend

Spring Boot 4 REST API. Base package `com.proofly`.

```bash
./mvnw spring-boot:run   # needs JWT_SECRET and DB_PASSWORD exported
./mvnw test              # 123 tests, H2 -- no MySQL or env vars needed
./mvnw clean package     # runs the tests, then builds the jar
```

Configuration is read from the environment; `.env.example` lists every
variable. Nothing in this folder contains a password.

See [../docs/SETUP.md](../docs/SETUP.md) to get it running,
[../docs/api/README.md](../docs/api/README.md) for the endpoints, and
[../CLAUDE.md](../CLAUDE.md) for the architectural notes.
