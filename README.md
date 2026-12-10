# Disaster Intelligence Platform

A final-year portfolio project for exploring historical Maharashtra river
discharge and India Meteorological Department rainfall data. It is a
coordination and analysis prototype, not a live monitoring or emergency-warning
service, and it is not a replacement for emergency number 112.

## Monorepo layout

- `frontend/` — React, Vite, Tailwind, and Leaflet public and staff interface.
- `analytics-service/` — FastAPI triggers, district aggregation, and data
  analysis utilities.
- `core-service/` — Java 17 and Spring Boot API, staff JWT authentication,
  check-ins, shelters, alerts, and SOS coordination.
- `infra/` — local Docker Compose configuration for PostgreSQL/PostGIS,
  LocalStack, and the services.
- `datasets/` — source datasets and the filtered Maharashtra district
  boundaries.
- `data/district_display_names.json` — display aliases for renamed districts.

## Start the local services

Requirements: Docker Desktop with Compose, Node.js 20+, and Python 3.12+ for
local frontend and analytics development. Java 17 and Maven are needed to run
the core service outside Docker.

From the repository root, optionally copy the example environment file:

```powershell
Copy-Item .env.example .env
```

Start PostgreSQL/PostGIS, the analytics service, the core service, and
LocalStack:

```powershell
docker compose -f infra/docker-compose.yml up --build
```

Alternatively, run `make up` when GNU Make is installed. The same Compose
configuration can be started from `infra/` with `docker compose up --build`.
The Compose file supplies local-only defaults, so `.env` is optional; do not
use these defaults outside development.

Service URLs:

- Frontend: <http://localhost:5173>
- Analytics API and docs: <http://localhost:8000> and <http://localhost:8000/docs>
- Core health: <http://localhost:8080/health>
- PostgreSQL/PostGIS: `localhost:5432`
- LocalStack edge endpoint: <http://localhost:4566>

Stop the services with `docker compose -f infra/docker-compose.yml down`.
Database and LocalStack data use named Docker volumes.

## Run the frontend locally

```powershell
cd frontend
npm install
npm run dev
```

Open the Vite URL (normally <http://localhost:5173>). The development API
configuration allows that origin.

## Run the analytics service locally

```powershell
cd analytics-service
py -3.12 -m venv .venv
.\.venv\Scripts\Activate.ps1
python -m pip install --upgrade pip
python -m pip install -r requirements.txt
python -m uvicorn src.api:app --reload --host 127.0.0.1 --port 8000
```

The API reads historical source data from `datasets/raw/` at the repository
root. Run the analytics tests from `analytics-service/`:

```powershell
$env:PYTEST_DISABLE_PLUGIN_AUTOLOAD = '1'
python -m pytest -q
```

## Core service and staff accounts

The core service targets Java 17 and Spring Boot 3. A Java 17 JDK is required;
the Maven wrapper downloads Maven 3.9.16 on its first run, so a separate Maven
installation is not needed. Run from `core-service/`:

```powershell
$env:MAVEN_OPTS = '-Xmx512m'
.\mvnw.cmd spring-boot:run
```

Run the JUnit suite with:

```powershell
$env:MAVEN_OPTS = '-Xmx512m'
.\mvnw.cmd test
```

On macOS or Linux, use `./mvnw` in place of `mvnw.cmd`. Some integration tests
use Testcontainers and require Docker. Staff can sign in as `COMMAND_ADMIN`,
`RESCUE_TEAM`, or `SHELTER_MANAGER`. A command administrator creates staff
accounts; public registration and citizen accounts are disabled. Development
seed accounts are available only with the `dev` profile.

### Local development staff login

When running with Docker Compose locally (or with the `dev` Spring profile
outside Docker), a single `COMMAND_ADMIN` account is seeded on startup if
`DEV_ADMIN_EMAIL` and `DEV_ADMIN_PASSWORD` are set in your `.env` file. The
account is created idempotently (only once) and the password is BCrypt-hashed.

- **Staff login page**: `http://localhost:5173/login` (or the core service
  `/api/auth/login` endpoint directly)
- **Email**: set via `DEV_ADMIN_EMAIL` in `.env` (default in `.env.example` is
  `admin@local.test`)
- **Password**: set via `DEV_ADMIN_PASSWORD` in `.env` — use a generated strong
  random password of at least 16 characters. Do not use a guessable password.
  **Never use this account outside local development.**

To create your local `.env` with a secure password:

```powershell
Copy-Item .env.example .env
# Edit .env and set DEV_ADMIN_PASSWORD to a generated 24+ character secret
```

If `DEV_ADMIN_PASSWORD` is not set or is blank, no account is created and a
warning is logged.

**Production note**: In production (no `dev` profile), staff accounts are
created only by an existing `COMMAND_ADMIN` via `POST /api/admin/users`. The
development seeder does not run outside the `dev` profile and must not be used
in deployed environments.

## Public and staff access

Public app pages do not require an account: the map, forecasts, flood and
drought indicators, nearby shelters, SOS form, and check-in lookup. Public
check-in lookup requires the exact name or check-in reference together with the
phone number. It applies rate limits and returns only whether a match exists,
the recorded shelter name when available, and the check-in time. A missing
record and a wrong phone receive the same response.

Anonymous SOS reports require a contact phone number and are marked
**unverified**. Photo attachment is not available yet; the page makes clear
that no file is uploaded. Only the command center, shelter management, rescue
team tools, and alert management require staff sign-in. There is no public
sign-up page.

## Trigger indicators

Flood and drought use the same levels and colours across the map, charts,
district drought view, and alerts:

| Level | Label | Colour |
| --- | --- | --- |
| `NONE` | None | `#64748b` |
| `TRIGGER_1` | Trigger 1 · Watch | `#eab308` |
| `TRIGGER_2` | Trigger 2 · Warning | `#f97316` |
| `TRIGGER_3` | Trigger 3 · Severe | `#dc2626` |
| `INSUFFICIENT_DATA` | Insufficient data | `#94a3b8` |

Flood triggers compare station discharge forecasts with station-specific
historical P90/P95/P99 levels. TRIGGER_3 also uses the configured inclusive
64.5 mm per 24-hour heavy-rain threshold. These are high-flow triggers and
model-based advisories, not flood warnings.

Drought indicators are calculated by district. SPI needs at least 30 years of
comparable data; seasonal rainfall deficit needs at least 10 complete prior
years. If required observations are missing or those baselines are too short,
the result is `INSUFFICIENT_DATA`. Missing observations are never filled in.
The UI shows the reason values and the years used. These are drought
indicators, not official drought declarations. Threshold details and
configuration are in [TRIGGERS.md](TRIGGERS.md).

## Data sources and attribution

The river API reads `datasets/raw/maharashtra_river_discharge.csv`; these are
historical records, not live station measurements. Rainfall analysis reads
`datasets/raw/RFone_imd_rf_1x1_2024.nc`, which covers 2024 only and is too short
for the configured drought baselines. Forecast and reanalysis sources, their
limitations, and licensing are documented in [DATA_SOURCES.md](DATA_SOURCES.md).
Simulated discharge, modelled results, and reanalysis data are labelled in the
application and must not be interpreted as official warnings.

District boundaries use the 2021 geoBoundaries India ADM2 dataset filtered to
Maharashtra (ODbL 1.0). The 2011 geoBoundaries India ADM1 Maharashtra boundary
(CC BY 2.5 India) is used only as an auxiliary filter. The app preserves each
district's source `shapeID` and shows configured display aliases alongside
source names; alias explanations are marked for verification against official
notifications. Attribution is also shown in the app footer. See
[DATA_SOURCES.md](DATA_SOURCES.md) for source and licence details.

Map tiles are provided by OpenStreetMap contributors and are subject to the
OpenStreetMap tile usage policy.

## Checks

Run one service's checks at a time on memory-limited machines.

Frontend, from `frontend/`:

```powershell
npm test
npm run lint
npm run build
```

Analytics, from `analytics-service/`:

```powershell
$env:PYTEST_DISABLE_PLUGIN_AUTOLOAD = '1'
python -m pytest -q
```

Core service, from `core-service/`:

```powershell
$env:MAVEN_OPTS = '-Xmx512m'
mvn test
```

The core JUnit suite includes Testcontainers tests that need a running Docker
daemon.

## More documentation

- [Flood and drought trigger rules](TRIGGERS.md)
- [Data sources and attribution](DATA_SOURCES.md)
- [Phase 1 technical documentation](documentation/PHASE1_TECHNICAL.md)
- [Presentation outline](documentation/PHASE1_PRESENTATION_OUTLINE.md)
