# API contract

Shared contract between `backend/` (Spring Boot, port 8080) and `frontend/` (React, Vite dev server on 5173, proxying `/api` and `/ws` to 8080).

All JSON. Timestamps are ISO-8601 UTC strings (`2026-12-10T14:03:21.512Z`). Ids are numbers (Java `long`).

## Auth

Stateless JWT (HS256, 8 h expiry). Send `Authorization: Bearer <token>` on every `/api/**` call except login.

`POST /api/auth/login`
```json
{ "username": "dispatcher.north", "password": "demo123" }
```
`200`
```json
{
  "token": "eyJ...",
  "user": { "id": 1, "username": "dispatcher.north", "displayName": "Anna Kowalska",
            "role": "DISPATCHER", "agencyId": 1, "agencyName": "North County PD" }
}
```
`401` problem JSON on bad credentials.

`GET /api/auth/me` returns the same `user` object.

### Roles
- `DISPATCHER`: create and update incidents, assign and unassign units, change any unit's status.
- `OFFICER`: read everything in their agency. Can change the status of **their own unit only** (the user has `unitId`). Can't create incidents.
- `ADMIN`: everything a dispatcher can do, plus read the agency-wide audit log.

### Multi-tenancy
Every row belongs to an agency. A user only ever sees and changes data of their own agency. Ids from another agency return `404` (not `403`, so nothing leaks).

### Seeded demo users (password `demo123`)
| username | role | agency |
|---|---|---|
| dispatcher.north | DISPATCHER | North County PD (id 1) |
| officer.north | OFFICER (unit `N-12`) | North County PD |
| admin.north | ADMIN | North County PD |
| dispatcher.south | DISPATCHER | South Valley PD (id 2) |

Each agency has about 8 units with call signs like `N-11`, `N-12` / `S-21`.

## Enums
- `IncidentType`: `MEDICAL`, `FIRE`, `TRAFFIC`, `THEFT`, `ASSAULT`, `BURGLARY`, `DISTURBANCE`, `OTHER`
- `Priority`: `P1` (most urgent), `P2`, `P3`, `P4`
- `IncidentStatus`: `NEW`, `DISPATCHED`, `ON_SCENE`, `CLOSED`
- `UnitStatus`: `AVAILABLE`, `EN_ROUTE`, `ON_SCENE`, `OUT_OF_SERVICE`

## Incidents

`Incident`
```json
{
  "id": 123,
  "number": "INC-2026-000123",
  "type": "MEDICAL",
  "priority": "P1",
  "status": "DISPATCHED",
  "address": "12 Oak Street",
  "description": "Elderly man collapsed, breathing",
  "createdAt": "...", "updatedAt": "...",
  "createdBy": "dispatcher.north",
  "version": 3,
  "assignedUnits": [ { "unitId": 5, "callSign": "N-12", "status": "EN_ROUTE" } ]
}
```

`GET /api/incidents?status=NEW,DISPATCHED&priority=P1&type=FIRE&q=oak&cursor=<opaque>&size=50`
- All filters are optional. `status`, `priority` and `type` accept comma-separated lists. `q` searches the address and description (case-insensitive, contains).
- Sorted by `createdAt DESC, id DESC`. **Keyset pagination:** `cursor` is an opaque string from the previous page. `size` defaults to 50, max 200.
- `200`: `{ "items": [Incident], "nextCursor": "..." | null }`

`GET /api/incidents/{id}`: `200` Incident, or `404`.

`POST /api/incidents` (DISPATCHER, ADMIN)
```json
{ "type": "FIRE", "priority": "P1", "address": "5 Mill Road", "description": "Smoke from roof" }
```
- Validation: address 3–200 chars, description up to 2000, type and priority required.
- `201` Incident, with a `Location` header. `status` starts at `NEW`.

`PATCH /api/incidents/{id}` (DISPATCHER, ADMIN)
```json
{ "status": "CLOSED", "priority": "P2", "description": "...", "version": 3 }
```
- All fields are optional except `version` (optimistic locking).
  - Stale `version` → `409` problem with `"code": "STALE_VERSION"`.
  - Illegal status move → `409` with `"code": "INVALID_TRANSITION"`.
- Allowed transitions: `NEW→DISPATCHED`, `DISPATCHED→ON_SCENE`, `ON_SCENE→CLOSED`, `NEW|DISPATCHED→CLOSED`.
- Closing an incident releases its units: they go back to `AVAILABLE` and are unassigned.
- `200` Incident.

`POST /api/incidents/{id}/assignments` (DISPATCHER, ADMIN): `{ "unitId": 5 }`
- The unit must be `AVAILABLE`, otherwise `409` `"code": "UNIT_BUSY"`.
- The unit becomes `EN_ROUTE`, and the incident becomes `DISPATCHED` if it was `NEW`.
- `200` Incident.

`DELETE /api/incidents/{id}/assignments/{unitId}` (DISPATCHER, ADMIN): the unit goes back to `AVAILABLE`. `200` Incident.

`GET /api/incidents/{id}/audit`: `200` `[AuditEntry]`, oldest first.

## Units

`Unit`
```json
{ "id": 5, "callSign": "N-12", "status": "EN_ROUTE", "incidentId": 123, "incidentNumber": "INC-2026-000123", "updatedAt": "..." }
```
`GET /api/units`: `200` `[Unit]`, sorted by call sign.

`PATCH /api/units/{id}/status`: `{ "status": "ON_SCENE" }`
- DISPATCHER/ADMIN can change any unit; OFFICER only their own (otherwise `403`).
- Setting `ON_SCENE` while assigned also moves the incident to `ON_SCENE` if it was `DISPATCHED`.
- `200` Unit.

## Audit

`AuditEntry`
```json
{ "id": 9, "at": "...", "actor": "dispatcher.north", "action": "INCIDENT_CREATED",
  "entityType": "INCIDENT", "entityId": 123, "details": "priority=P1 type=FIRE" }
```
- Actions: `INCIDENT_CREATED`, `INCIDENT_UPDATED`, `STATUS_CHANGED`, `UNIT_ASSIGNED`, `UNIT_UNASSIGNED`, `UNIT_STATUS_CHANGED`.
- Append-only: there's no API to edit or delete entries.
- `GET /api/audit?cursor=&size=` (ADMIN only): the agency-wide log, newest first, as `{ items, nextCursor }`.

## Notifications

Created for the agency when a **P1 or P2** incident is created, when a unit is assigned (for the officer of that unit), and when an incident is closed. They're delivered through an in-process priority queue: P1 goes before everything else. The queue sits behind an interface so it could be replaced by SQS/Kafka later.

`Notification`
```json
{ "id": 4, "priority": "P1", "message": "P1 FIRE at 5 Mill Road", "incidentId": 123, "createdAt": "...", "read": false }
```
- `GET /api/notifications?unreadOnly=true`: `200` `[Notification]`, newest first, max 50.
- `POST /api/notifications/{id}/read`: `204`.

## Real-time (WebSocket, STOMP)

- **Endpoint:** `ws://<host>/ws`, native WebSocket, STOMP 1.2, no SockJS.
- **Auth:** send `Authorization: Bearer <token>` in the STOMP `CONNECT` headers. Bad or missing token → the connection is rejected.
- **Subscribe:** `/topic/agency.{agencyId}`. The server rejects subscriptions to another agency's topic.
- **Messages:** `{ "type": "INCIDENT_CREATED" | "INCIDENT_UPDATED" | "UNIT_UPDATED" | "NOTIFICATION", "payload": Incident | Unit | Notification }`
- Sent after the database transaction commits (`@TransactionalEventListener(AFTER_COMMIT)`).

## Errors

RFC 7807 `application/problem+json`:
```json
{ "type": "about:blank", "title": "Conflict", "status": 409, "detail": "Incident was changed by someone else",
  "code": "STALE_VERSION", "errors": { "address": "size must be between 3 and 200" } }
```
`errors` is only present on `400` validation failures.

## Health and docs
- `GET /actuator/health` (public).
- OpenAPI UI at `/swagger-ui.html` (springdoc).
