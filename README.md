# Dispatch Board

A small computer-aided dispatch (CAD) system for police agencies. Dispatchers take incidents, assign units and track them on a live board. Officers update their own unit's status. Every change is audited.

**Stack:** Java 17 · Spring Boot 3.5 · PostgreSQL 16 · Flyway · Spring Security (JWT) · STOMP over WebSocket · React 19 · TypeScript · TanStack Query · Vite

![Dispatch board](docs/screenshots/board.jpg)

## Features

- **Incident queue:** create, filter (status, priority, type, free-text search) and page through incidents. Colours show priority, and each row shows the incident's age.
- **Units:** assign or unassign units. Unit status changes follow the incident lifecycle: assigning a unit puts it en route, setting it on scene moves the incident on scene, and closing the incident frees its units.
- **Live board:** every connected client gets incident and unit changes over WebSocket, broadcast only after the database transaction commits.
- **Priority notifications:** P1 alerts are delivered ahead of everything else through a priority queue behind a `NotificationDispatcher` interface.
- **Multi-tenant:** each agency only ever sees its own data. Ids from another agency return `404`, so nothing leaks.
- **Roles:**
  - dispatcher: manages incidents and units
  - officer: read-only, except for their own unit's status
  - admin: everything a dispatcher can do, plus the agency-wide audit log
- **Audit trail:** append-only, enforced in the code and by a database trigger.
- **Safe concurrent edits:** optimistic locking. If two dispatchers edit the same incident, the second one gets `409 STALE_VERSION` instead of silently overwriting the first.

| New P1 incident with live alert | Live update from an officer's unit |
|---|---|
| ![New P1 incident](docs/screenshots/new-p1-incident.jpg) | ![Live update](docs/screenshots/incident-live-update.jpg) |

## Run it locally (no Docker or database install needed)

Requirements: JDK 17+, Maven 3.9+, Node 20+.

```bash
# 1. Back end: starts an embedded PostgreSQL, runs migrations and loads demo data
cd backend
mvn spring-boot:run -Dspring-boot.run.profiles=local

# 2. Front end (second terminal): proxies /api and /ws to localhost:8080
cd frontend
npm install
npm run dev
```

Open http://localhost:5173. The password for all demo accounts is `demo123`:

| User | Role |
|---|---|
| `dispatcher.north` | Dispatcher, North County PD |
| `officer.north` | Officer, unit N-12 |
| `admin.north` | Admin, North County PD |
| `dispatcher.south` | Dispatcher, South Valley PD (a separate agency) |

API docs are at http://localhost:8080/swagger-ui.html.

The front end can also run on its own against a mocked API: `npm run dev:mock`.

## Run with Docker Compose

```bash
export JWT_SECRET=$(openssl rand -base64 48)
docker compose up --build
```

Then open http://localhost:8081.

## Tests

```bash
cd backend && mvn -B clean verify   # 37 unit tests + 53 integration tests on a real (embedded) PostgreSQL
cd frontend && npm test             # 50 tests (Vitest + React Testing Library + MSW)
```

GitHub Actions runs both test suites, plus the linter and the production build, on every push. It also builds the Docker images, starts the Compose stack and checks login, the incident list and the WebSocket connection.

## Performance

1,000,000 incidents in one agency, PostgreSQL 16, warm cache (details in [backend/PERFORMANCE.md](backend/PERFORMANCE.md)):

| Query | Time |
|---|---|
| First page of the board | 0.06 ms |
| Page after 500,000 rows (keyset pagination) | 0.05 ms |
| Same page using `OFFSET 500000` | 209 ms |
| Filter by status + priority | 0.07 ms |
| Free-text address search (trigram index) | 1–13 ms |

## Design decisions

The highlights (more in [backend/README.md](backend/README.md) and [frontend/README.md](frontend/README.md)):

- **PostgreSQL as the system of record.** Incidents, units, assignments and audit entries are relational and need transactions, constraints and strong consistency. Search uses a `pg_trgm` index. At larger scale, a dedicated search store (OpenSearch) could sit alongside it.
- **Keyset pagination** with an opaque cursor `(createdAt, id)`. It stays fast at any depth, unlike `OFFSET`.
- **Optimistic locking** (`@Version`), so concurrent dispatchers can't silently overwrite each other.
- **Events after commit** (`@TransactionalEventListener(AFTER_COMMIT)`). Clients never see changes that were rolled back.
- **Notification queue behind an interface.** The in-process priority queue would be replaced by a transactional outbox plus SQS/Kafka in production, so a crash between commit and delivery can't lose an alert.
- **Tenant isolation** comes from the authenticated principal, never from request parameters.
- **Front-end state:** server data lives in TanStack Query, and live WebSocket messages patch that cache directly instead of triggering refetches.

## Project layout

```
backend/    Spring Boot API (see backend/README.md)
frontend/   React app (see frontend/README.md)
docs/       API contract and screenshots
```

## License

MIT
