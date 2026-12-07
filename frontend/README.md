# Frontend

The React/Vite dashboard for the Disaster Intelligence Platform.

## Local development

Install Node.js 20+ and the npm dependencies:

```powershell
npm install
npm run dev
```

The frontend is normally served at <http://localhost:5173> and calls
core-service at `http://127.0.0.1:8080`. Set `VITE_API_BASE_URL` when the core
service is hosted elsewhere. Start the local services using the
[repository setup instructions](../README.md#start-the-local-services).

Sign in with a core-service account. The frontend stores the access and refresh
JWTs in browser local storage, refreshes access tokens when needed, and uses
the role claim for page navigation and route guards. The core service remains
the authority for authorization.

The command-center queue, alerts list, self check-in, and pre-signed photo
upload show "Not available yet" because their API routes are not implemented.
The [proposed API contracts](../docs/api-contracts.md) document possible
follow-up endpoints without changing the backend.

## Validation

```powershell
npm run lint
npm test
npm run build
```
