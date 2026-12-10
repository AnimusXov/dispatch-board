# Dispatch Board: backend

REST + WebSocket API for a small computer-aided dispatch (CAD) board used by police agencies:
dispatchers create incidents, assign patrol units and track them to closure, and every screen
updates live. The API contract shared with the React front end is
[`../docs/api-contract.md`](../docs/api-contract.md).

**Stack:** Java 17, Spring Boot 3.5 (Web, Validation, Data JPA, Security with the OAuth2
resource server for stateless JWT, WebSocket/STOMP, Actuator), PostgreSQL 16, Flyway,
springdoc-openapi. Tests: JUnit 5, MockMvc, a real STOMP client, and embedded PostgreSQL (no
Docker needed).

## Running it

### Locally, with no database installed

```bash
mvn spring-boot:run -Dspring-boot.run.profiles=local
```

The `local` profile starts a real PostgreSQL 16 from bundled binaries
(`LocalEmbeddedPostgresConfig`), runs the Flyway migrations including demo data, and serves the
API on <http://localhost:8080>. The data is thrown away on shutdown. Set `LOCAL_DB_PORT=54320`
to get a fixed port you can connect a SQL client to (user/password `postgres`).

- Swagger UI: <http://localhost:8080/swagger-ui.html> (log in with `POST /api/auth/login`, then
  "Authorize" with the token)
- Health: <http://localhost:8080/actuator/health>
- WebSocket (STOMP): `ws://localhost:8080/ws`

Demo users, all with password `demo123`:

| username | role | agency |
|---|---|---|
| `dispatcher.north` | DISPATCHER | North County PD |
| `officer.north` | OFFICER, crews unit `N-12` | North County PD |
| `admin.north` | ADMIN | North County PD |
| `dispatcher.south` | DISPATCHER | South Valley PD |
| `officer.south` | OFFICER, crews unit `S-22` | South Valley PD |

Each agency has 8 units and 30 incidents in mixed states.

```bash
TOKEN=$(curl -s localhost:8080/api/auth/login -H 'Content-Type: application/json' \
  -d '{"username":"dispatcher.north","password":"demo123"}' | jq -r .token)
curl -s "localhost:8080/api/incidents?status=NEW,DISPATCHED&size=5" -H "Authorization: Bearer $TOKEN" | jq
```

### Against a real PostgreSQL (Docker Compose, production)

The default profile reads its settings from the environment:

| Variable | Required | Meaning |
|---|---|---|
| `DB_URL` | yes | JDBC URL, e.g. `jdbc:postgresql://db:5432/dispatch` |
| `DB_USERNAME`, `DB_PASSWORD` | yes | database credentials |
| `JWT_SECRET` | yes | base64-encoded HMAC key, at least 256 bits (`openssl rand -base64 32`). The app refuses to start without it. |
| `ALLOWED_ORIGINS` | no | comma-separated browser origins for CORS and the WebSocket handshake (default `http://localhost:5173`) |
| `FLYWAY_LOCATIONS` | no | default `classpath:db/migration,classpath:db/seed`. Use `classpath:db/migration` to start without demo data. |
| `DB_POOL_SIZE`, `PORT` | no | Hikari pool size (10), HTTP port (8080) |

The database needs the `pg_trgm` extension available (`CREATE EXTENSION` runs in the first
migration). It ships with standard PostgreSQL packages and with Amazon RDS / Aurora.

```bash
docker build -t dispatch-board-api .
docker run -p 8080:8080 -e DB_URL=... -e DB_USERNAME=... -e DB_PASSWORD=... -e JWT_SECRET=... dispatch-board-api
```

The `Dockerfile` is multi-stage: a Maven build, then a JRE 17 runtime with layered jar
extraction, running as a non-root user with a health check. The Maven profile `-Pdocker` leaves
the embedded-PostgreSQL binaries out of the image.

### Tests

```bash
mvn -B clean verify
```

37 unit tests (Surefire) and 53 integration tests (`*IT`, Failsafe). The integration tests run
the full application against an embedded PostgreSQL 16 and need no Docker. The opt-in
1M-row performance check is described in [PERFORMANCE.md](PERFORMANCE.md).

## Architecture

```
io.github.animusxov.dispatch
├── auth           login, /me (AuthController, AuthService, DTOs)
├── security       JWT issue/verify, CurrentUser principal, problem-JSON 401/403, CORS
├── incident       Incident + IncidentAssignment entities, status state machine, list query,
│                  IncidentService (create/update/assign/unassign), IncidentController
├── unit           Unit entity, UnitService (status changes), UnitController, UnitViews
├── audit          append-only AuditEntry, AuditService, agency-wide log endpoint
├── notification   NotificationDispatcher (interface) + in-process priority queue, persistence, API
├── realtime       STOMP config, CONNECT/SUBSCRIBE interceptor, after-commit broadcaster
├── agency, user   tenant and user entities
├── common         error model (ErrorCode, ApiException, ApiExceptionHandler), keyset cursor, time
├── config         typed properties, Jackson, OpenAPI, clock, local embedded PostgreSQL
└── perf           bulk incident loader (opt-in, `perf` profile)
```

The code is layered in the usual Spring way (controller, then service, then repository).
Controllers take and return records (DTOs) and never expose entities. Services hold the
transaction boundaries and business rules. Repositories are Spring Data interfaces; the one
dynamic query uses the Criteria API.

### Request flow (e.g. `POST /api/incidents/{id}/assignments`)

1. **Security filter chain:** the resource server checks the `Bearer` JWT (HS256 signature,
   expiry, issuer) and turns its claims into a `CurrentUser(id, username, agencyId, role,
   unitId)`. There is no session and no database hit.
2. **Controller:** `@PreAuthorize("hasAnyRole('DISPATCHER','ADMIN')")` checks the role. The body
   is validated with Bean Validation (failures become a 400 with an `errors` map).
3. **Service, one transaction:** it loads the incident and unit **by id and agency** (another
   agency's id is a plain 404), checks the rules (closed incident gives `INVALID_TRANSITION`,
   unit not `AVAILABLE` gives `UNIT_BUSY`), and changes the entities. It writes the audit
   entries through `AuditService` (same transaction) and publishes events
   (`IncidentChangedEvent`, `UnitChangedEvent`, `NotificationRequest`) with
   `ApplicationEventPublisher`.
4. **Commit:** JPA flushes with `@Version` checks. A lost update rolls everything back and
   becomes a 409 `STALE_VERSION`.
5. **After commit:** `@TransactionalEventListener(AFTER_COMMIT)` listeners broadcast
   `INCIDENT_UPDATED` / `UNIT_UPDATED` to `/topic/agency.{id}` and hand notifications to the
   `NotificationDispatcher`. A worker thread persists each notification and pushes it as
   `NOTIFICATION`. If the transaction rolled back, none of this happens.
6. **Errors:** anywhere along the way, an exception becomes RFC 7807 `application/problem+json`
   with a `code` (`ApiExceptionHandler` and `ProblemSecurityHandlers`).

### Multi-tenancy

The agency id comes **only** from the authenticated principal, never from a path or query
parameter. Every repository method that reads tenant data takes it (`findByIdAndAgencyId`,
`search(agencyId, ...)`, and so on), and every list index leads with `agency_id`. Ids from
another agency return 404 rather than 403, so their existence isn't revealed. WebSocket clients
can only subscribe to their own agency's topic. The integration tests cover cross-agency access
for every incident endpoint, for units and for notifications.

### Security

- Stateless JWT (HS256, 8 h). Spring's resource-server support is used instead of a hand-rolled
  filter. Tokens are signed and checked with Nimbus. The key comes from `JWT_SECRET`, and
  startup fails if it is missing or shorter than 256 bits. Only the `local` profile has a
  default, and it is marked dev-only.
- Passwords are stored as bcrypt. Login takes the same time whether or not the username exists
  (it compares against a dummy hash).
- There's no CSRF protection because nothing is authenticated by cookie. CORS is limited to the
  configured origins.
- Roles: DISPATCHER and ADMIN run the board, ADMIN also reads the agency audit log, and OFFICER
  is read-only except for the status of **their own** unit. That last rule is a data-level check
  in `UnitService`, since a role annotation can't express it.
- WebSocket: the HTTP handshake is open, and the STOMP `CONNECT` frame must carry a valid token
  (`StompAuthChannelInterceptor`). Otherwise the server answers with an ERROR frame and closes
  the connection. `SUBSCRIBE` to any destination other than `/topic/agency.{ownAgencyId}` is
  refused the same way. `SEND` is refused: clients only listen.

## Design decisions and trade-offs

**PostgreSQL, and only PostgreSQL (no H2 in tests).** The design relies on Postgres features:
partial unique indexes (one active assignment per unit), CHECK constraints for enums, `pg_trgm`
GIN indexes for contains-search, `UPDATE ... RETURNING` for gap-free per-agency incident
numbers, `ON CONFLICT DO NOTHING` for idempotent "mark read", and a trigger that makes the
audit table append-only. An in-memory database would either reject these or behave differently.
So tests and local runs use real PostgreSQL 16 binaries (zonky embedded-postgres), which also
works on machines without Docker. Testcontainers would be just as good where Docker is
available.

**Keyset pagination with an opaque cursor.** The board is a feed sorted newest-first, which
keyset pagination fits well. Its cost doesn't depend on depth (0.05 ms at row 500,000, against
209 ms with `OFFSET`; see [PERFORMANCE.md](PERFORMANCE.md)), and pages don't shift when new
incidents arrive mid-scroll. The cursor is base64url of `v1|createdAt|id`. It's opaque to
clients, so the format can change. The trade-off is that you can't jump to page N or show an
exact total. Dispatch screens don't need either, and leaving out `COUNT(*)` also helps
performance.

**Optimistic locking.** Dispatchers rarely edit the same incident at the same moment, and when
they do, silently overwriting each other is the worst outcome. So incidents carry a JPA
`@Version`, clients send back the version they saw, and a mismatch gives a 409 `STALE_VERSION`
for the UI to resolve. There are no long-held row locks and no deadlocks. Units are versioned
too. Assigning or releasing a unit, or changing an assigned unit's status, also bumps the
incident's version. That makes "close" racing "assign" impossible to interleave badly: one side
gets a 409. The partial unique index is the last line of defence against a unit being active on
two incidents.

**State machine in the domain.** `IncidentStatus.canTransitionTo` holds the allowed moves.
`Incident.changeStatus` is the only way to change status and throws `INVALID_TRANSITION`, so the
rule can't be bypassed by another service method.

**Events after commit.** WebSocket broadcasts and notifications are side effects that can't be
rolled back. Publishing them from `@TransactionalEventListener(AFTER_COMMIT)` means clients
never see a change that didn't happen (stale version, busy unit, validation error). When a
client refetches after a message, it reads committed data. Events carry a DTO snapshot taken
inside the transaction, so listeners never touch lazy entities. The trade-off is the gap
between commit and publish: if the process dies there, a committed change isn't broadcast.
Clients recover by refetching on reconnect. A transactional outbox would close the gap (next
paragraph).

**In-process notification queue behind an interface.** `NotificationDispatcher` has one
implementation: a `PriorityBlockingQueue` (P1 first, FIFO within a priority thanks to a sequence
number as tie-breaker) drained by one worker thread. The worker persists each notification and
then pushes it over STOMP. It's simple and has no extra infrastructure, but it's single-JVM and
in-memory. On AWS the same interface would be backed by an **outbox table** written in the
business transaction, plus a relay publishing to **SQS** (with separate queues or message
priority per P-level and a DLQ) or **Kafka** (topic per agency, keyed by incident). Consumers
would persist and fan out notifications. With several API instances, the STOMP simple broker
would also be replaced by a broker relay (Amazon MQ / RabbitMQ) or Redis pub/sub, so every
instance's clients get every message.

**Append-only audit.** Audit entries are written by `AuditService.record` with
`Propagation.MANDATORY`, so they commit or roll back with the change they describe. The entity
is `@Immutable`, the repository extends plain `Repository` (no delete methods), and a database
trigger rejects `UPDATE`/`DELETE`. The actor's username is stored as text, so the log survives
user changes. Unit status changes are logged against the unit, and assignment changes against
the incident.

**Incident numbers.** These are `INC-<year>-<6-digit per-agency sequence>`. The counter lives on
the agency row, and `UPDATE ... RETURNING` serialises concurrent creates per agency. Numbers are
gap-free (a rolled-back create releases its number), unlike a database sequence. The cost is
that creates within one agency are serialised for the duration of the transaction, which is fine
at dispatch volumes. The sequence doesn't restart each year.

**Time.** Timestamps are `timestamptz`, handled as `Instant`, truncated to milliseconds once
(`TimeSource`). That way the stored value, the JSON value (`2026-12-10T14:03:21.512Z`, as in the
contract) and the cursor are all identical.

## Testing approach

- **Unit tests** cover the logic that has no I/O: the status transition table (every pair), the
  cursor (round trip, precision, tampering), the notification queue (priority order, FIFO within
  a priority, concurrent producers), the dispatcher worker (order, resilience to a failing
  store, personal notifications not broadcast), and LIKE escaping.
- **Integration tests** run the whole application on a random port against embedded PostgreSQL
  with all migrations. Zonky gives each test method a fresh copy of the migrated database from a
  template, so tests are independent. They cover the contract: login ok/fail, 401/403 as problem
  JSON, create with 201/Location/400 errors map/OFFICER 403, filters plus keyset pages that stay
  stable while new rows arrive, cross-agency 404s, `STALE_VERSION`, `INVALID_TRANSITION`,
  `UNIT_BUSY`, closing releases units, officer-own-unit rule, audit trail contents (and nothing
  written on failure), and notifications for P1/P2, assignment and closing, with per-user read
  state.
- **WebSocket test:** a real STOMP client connects with a JWT, subscribes to its agency topic,
  creates an incident over HTTP and receives `INCIDENT_CREATED`, `INCIDENT_UPDATED` +
  `UNIT_UPDATED` and `NOTIFICATION`. Subscribing to another agency's topic, connecting without a
  token and connecting with a bad token are all rejected. A rolled-back PATCH produces no
  message.
- **Performance check** (opt-in): 1M rows, `EXPLAIN (ANALYZE, BUFFERS)` plus endpoint timings;
  see [PERFORMANCE.md](PERFORMANCE.md).

## Contract notes

The implementation follows `docs/api-contract.md`. Where the contract leaves room, the behaviour
is:

- `user` (login and `/me`) also has `unitId`: the officer's unit, null for others.
- `PATCH /api/incidents/{id}` also accepts `type` and `address`. A request with no actual change
  returns the incident unchanged (no version bump). Setting the current status again is a no-op,
  not an invalid transition.
- A unit set to `AVAILABLE` or `OUT_OF_SERVICE` through `PATCH /api/units/{id}/status` leaves its
  incident (the assignment is released). The incident does not go back to `NEW` when its last
  unit leaves, because the lifecycle has no such move.
- Assigning to a `CLOSED` incident gives a 409 `INVALID_TRANSITION`. An `OUT_OF_SERVICE` unit is
  `UNIT_BUSY`. Unassigning a unit that isn't assigned gives a 404.
- Notifications use the incident's priority. P1/P2 creation and closing go to the whole agency
  and are pushed on the topic. An assignment notification goes only to the officer(s) crewing
  the unit and isn't broadcast (they get it from `GET /api/notifications`). Read state is per
  user.
- Error codes beyond the contract: `VALIDATION_FAILED`, `MALFORMED_REQUEST`, `INVALID_CURSOR`
  (400), `UNAUTHORIZED`, `BAD_CREDENTIALS` (401), `FORBIDDEN` (403), `NOT_FOUND` (404), `CONFLICT`
  (409, DB constraint race).
- `size` outside 1..200 is clamped rather than rejected.
