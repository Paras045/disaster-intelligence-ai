# Core service

Spring Boot 3 / Java 17 service for the Disaster Intelligence Platform. It
provides a PostGIS-backed initial schema, JWT registration/login/refresh, and
role-protected endpoints.

## Run locally

With Java 17 and Maven installed, and a reachable PostgreSQL/PostGIS database
configured through the datasource environment variables:

```powershell
mvn spring-boot:run
```

The public health endpoint is <http://localhost:8080/health>. Authentication
routes are `/api/auth/register`, `/api/auth/login`, and `/api/auth/refresh`.
The `/api/admin/ping` endpoint requires the `COMMAND_ADMIN` role.

## Tests

```powershell
mvn test
```

Smoke tests use an in-memory database. PostgreSQL/PostGIS integration tests
use Testcontainers and require Docker.

## Configuration

The service reads `SPRING_DATASOURCE_URL`,
`SPRING_DATASOURCE_USERNAME`, `SPRING_DATASOURCE_PASSWORD`, and `JWT_SECRET`.
Set a random JWT secret of at least 32 bytes. The configured default secret is
for local development only and must be replaced outside a local environment.

The initial Flyway schema is in `src/main/resources/db/migration/V1__initial_schema.sql`.
