# Core service

Spring Boot 3 / Java 17 service for the Disaster Intelligence Platform. It
provides a PostGIS-backed initial schema, JWT registration/login/refresh, and
role-protected endpoints. Shelter managers and command admins can manage
shelters and reserve beds; nearby shelters with open beds are publicly
searchable by distance.

## Run locally

With Java 17 and Maven installed, and a reachable PostgreSQL/PostGIS database
configured through the datasource environment variables:

```powershell
mvn spring-boot:run
```

The public health endpoint is <http://localhost:8080/health>. Authentication
routes are `/api/auth/register`, `/api/auth/login`, and `/api/auth/refresh`.
The `/api/admin/ping` endpoint requires the `COMMAND_ADMIN` role.
Shelter CRUD and `POST /api/shelters/{id}/reserve-beds` require the
`SHELTER_MANAGER` or `COMMAND_ADMIN` role. Public nearby search is available at
`GET /api/shelters/nearby?latitude=51.5&longitude=-0.1&radiusMeters=5000`.

## SOS reporting

`POST /sos` (also available at `/api/sos`) accepts authenticated or anonymous
reports and returns `202` after the report is queued. A contact phone is
required. Anonymous reports are stored as unverified; reports linked to an
account retain that account's user ID. The endpoint is limited to 10 anonymous
reports per IP per minute or 5 reports per authenticated user per minute.

The core service creates the `sos-reports` SQS queue and its
`sos-reports-dlq` dead-letter queue. Messages are retried up to three receives
before SQS redrives them. When running the service on the host instead of in
Compose, set `AWS_SQS_ENDPOINT=http://localhost:4566`; the Compose-network
default is `http://localstack:4566`.

The consumer merges reports into the nearest open incident of the same
category when it is within 100 meters. Incident status can be read at
`GET /sos/incidents/{id}` by a command admin or its assigned rescue team.
Status updates use `PATCH /sos/incidents/{id}/status`; command admins
triage and dispatch, while the assigned rescue team or a command admin can
close a dispatched incident. False-alarm updates require a reason. Only
command admins can manually change urgency at
`PATCH /sos/incidents/{id}/urgency`.

Urgency thresholds are in `application.yml` and are labelled
"Prototype rules, not an official triage standard." The configured count
thresholds are LOW 1-4, HIGH 5-9, and CRITICAL 10+; MEDICAL and TRAPPED_FLOOD
have a HIGH minimum and become CRITICAL at 5 or more affected people.

## Tests

```powershell
mvn test
```

Smoke tests use an in-memory database. PostgreSQL/PostGIS integration tests
use Testcontainers and require Docker. The integration suite includes
concurrent reservations against a shelter with limited beds and SOS report
merging/status-transition cases.

## Configuration

The service reads `SPRING_DATASOURCE_URL`,
`SPRING_DATASOURCE_USERNAME`, `SPRING_DATASOURCE_PASSWORD`, and `JWT_SECRET`.
Set a random JWT secret of at least 32 bytes. The configured default secret is
for local development only and must be replaced outside a local environment.

The initial Flyway schema is in `src/main/resources/db/migration/V1__initial_schema.sql`.

## Notifications and scheduled alerts

The V4 migration adds optional `foodPacketsCurrent`, `foodPacketsCapacity`,
`medicalKitsCurrent`, and `medicalKitsCapacity` shelter fields. Current stock
and capacity are nonnegative, and current stock cannot exceed a supplied
capacity. The alert job skips an inventory when either value is missing or
capacity is zero; it uses `ALERTS_LOW_STOCK_THRESHOLD` (default `0.15`).

Every 10 minutes, the scheduler creates de-duplicated alerts for low shelter
stock, CRITICAL incidents still in `SOS_RECEIVED` after
`ALERTS_CRITICAL_UNACKNOWLEDGED_AFTER` (default `PT15M`), and stations whose
discharge forecast for tomorrow has a HIGH risk level. Forecast alerts say
"model-based advisory" and explicitly do not claim to be flood predictions.
Alerts clear when the corresponding condition is known to have ended.

Development uses `LoggingNotificationService`. Set
`NOTIFICATIONS_SNS_SES_ENABLED=true`, `ALERTS_SNS_TOPIC_ARN`,
`ALERTS_SES_FROM_EMAIL`, and `ALERTS_SES_TO_EMAIL` to use the SNS and SES
implementation. Compose points that implementation at LocalStack by default;
set `NOTIFICATIONS_SNS_SES_ENDPOINT` to an empty value to use AWS endpoints
and the default AWS credential provider.

## Analytics integration

Flyway migration V3 imports the 93 river stations and adds an `analytics_snapshot`
JSONB column to SOS incidents. When a new incident is created, the core service
uses the nearest seeded station to capture its latest observation and discharge
forecast. If the analytics service is unavailable, the incident is still saved
with an `UNAVAILABLE` snapshot status.

The authenticated proxy routes are under `/api/analytics`, including
`/summary`, `/stations`, `/stations/{stationName}`,
`/live/stations/{stationName}`, and `/predict/stations/{stationName}`.
Downstream connection and read timeouts default to 2 and 3 seconds and can be
overridden with `ANALYTICS_CONNECT_TIMEOUT` and `ANALYTICS_READ_TIMEOUT`.
Analytics is available only on the internal Compose network; the proxy returns
`503` when the service cannot be reached. The frontend client defaults to
`http://127.0.0.1:8080` (overridable with `VITE_API_BASE_URL`) and sends a JWT
from the browser's `accessToken` local-storage entry.

## AWS demo deployment

The low-cost AWS demo stack, GitHub Actions workflow, one-time AWS setup,
live-URL command, limitations, and teardown steps are documented in the
[deployment README](../infra/README.md). AWS credentials are supplied through
GitHub OIDC and the EC2 instance profile; application secrets are read from
AWS Secrets Manager. Do not copy the local development defaults into AWS.
