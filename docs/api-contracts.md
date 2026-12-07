# Proposed core-service API contracts

**Proposal only.** These routes are not implemented by core-service. The
frontend does not call them and displays a visible "Not available yet" state
instead. Existing service behavior is unchanged.

## SOS incident queue

`GET /api/sos/incidents?page=0&size=50&status=SOS_RECEIVED&urgency=CRITICAL`

- Authentication: `COMMAND_ADMIN` and `RESCUE_TEAM`.
- Rescue-team results should be restricted to incidents assigned to that user;
  admins may see all incidents.
- Response: `{ "items": [<SosIncidentResponse>], "page": 0, "size": 50,
  "totalElements": 1 }`.
- Items should use the existing incident response fields, including status,
  urgency, coordinates, affected count, and status history.

The existing `GET /api/sos/incidents/{id}` and
`PATCH /api/sos/incidents/{id}/status` routes can already retrieve and update
one incident when its ID is known.

## Alerts list

`GET /api/alerts?active=true`

- Authentication: authenticated roles.
- Response: an array of alert rows with `id`, `title`, `description`,
  `severity`, `status`, `alertType`, `location` (`latitude`, `longitude`),
  `issuedBy` (nullable), `issuedAt`, and `expiresAt`.
- Responses should preserve the alert description and type so the frontend
  can keep `SIMULATED` and `MODEL-BASED ADVISORY` labels visible.

## Self check-in and lookup

`POST /api/check-ins`

- Authentication: `CITIZEN`; derive the user ID from the authenticated token.
- Request fields: `latitude` and `longitude` (numbers from the person's actual
  location) and optional `shelterId` (UUID or null).
- Response fields: `id` (UUID), `shelterId` (UUID or null), `latitude`,
  `longitude`, and `checkedInAt` (ISO-8601 timestamp).

`GET /api/check-ins/me`

- Authentication: `CITIZEN`.
- Response: the authenticated user's latest check-in in the same response
  shape, or `404` when the user has not checked in.

## Pre-signed SOS photo upload

`POST /api/sos/photo-upload-url`

- Authentication: `CITIZEN`.
- Request: `{ "file_name": "photo.jpg", "content_type": "image/jpeg" }`.
- Response: `{ "upload_url": "<short-lived pre-signed PUT URL>",
  "object_key": "<opaque object key>", "expires_at": "<ISO-8601 timestamp>" }`.
- The browser uploads the file with `PUT` to `upload_url`, then includes
  `photo_object_key` in the SOS report. The URL must be short-lived and scoped
  to the returned object key and declared content type.

The current SOS request DTO does not accept `photo_object_key`; adding that
field is part of the future backend contract, not this frontend task.

## Existing public shelter response limitation

`GET /api/shelters/nearby` currently returns distance and bed counts but no
coordinates. The frontend therefore displays those public results as a list,
not map pins. The existing manager/admin shelter response includes
`latitude` and `longitude`, so those roles can see shelter map markers. A
future public map-pin contract should add coordinates to
`NearbyShelterResponse`.
