# Run the Disaster Intelligence Platform

This is a local development and analysis prototype, not an emergency service
or a replacement for 112.

## Requirements

- Docker Desktop with Docker Compose
- Node.js and npm for the React frontend

The Compose stack builds the Java and Python services for you. To run either
service directly on your computer instead, see the service instructions in
[README.md](README.md).

## Start the backend services

Open PowerShell in the repository root (`disaster-intelligence-ai`). The
example environment file is optional; Compose has local-only defaults:

```powershell
if (-not (Test-Path .env)) { Copy-Item .env.example .env }
docker compose -f infra/docker-compose.yml up --build -d
```

The first run downloads images and builds the services, so it may take a few
minutes. Check startup and logs with:

```powershell
docker compose -f infra/docker-compose.yml ps
docker compose -f infra/docker-compose.yml logs -f
```

When the services are ready, open:

- Core API health: <http://localhost:8080/health>
- Analytics API documentation: <http://localhost:8000/docs>
- LocalStack: <http://localhost:4566>

## Start the frontend

Keep the backend running. Open a second PowerShell window in the repository
root, then run:

```powershell
Set-Location frontend
npm ci
npm run dev
```

Open the Vite URL shown in the terminal (usually <http://localhost:5173>).

## Stop the project

Stop the frontend with `Ctrl+C` in its terminal. Stop the backend services
from the repository root:

```powershell
docker compose -f infra/docker-compose.yml down
```

This keeps the database and LocalStack data in Docker volumes. To delete that
local data as well, run `docker compose -f infra/docker-compose.yml down -v`.

## Optional Make commands

If GNU Make is installed, the existing Makefile provides shortcuts from the
repository root:

```text
make up       Start the backend services and show their logs
make down     Stop backend services
make logs     Follow backend service logs
```
