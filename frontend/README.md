# Dispatch Board: front end

React + TypeScript client for the computer-aided dispatch (CAD) board. It implements
[`../docs/api-contract.md`](../docs/api-contract.md): incident queue, units panel, incident
detail with status transitions and unit assignment, notifications, live updates over STOMP and
an admin audit log.

Stack: Vite, React 19, TypeScript (strict), react-router 7, TanStack Query 5, `@stomp/stompjs`
(native WebSocket, no SockJS), zod (`zod/mini`) for response validation, hand-written CSS.
Tests use Vitest, React Testing Library and MSW.

## Running

Requires Node 22+ (developed on Node 24 / npm 11).

```bash
npm install

npm run dev:mock   # standalone: API served by Mock Service Worker in the browser
npm run dev        # against the Spring back end on http://localhost:8080
npm run build      # type-check (tsc -b) + production bundle in dist/
npm run preview    # serve dist/
npm test           # Vitest, once
npm run test:watch
npm run lint       # ESLint, zero warnings allowed
npm run format     # Prettier
```

Open http://localhost:5173. Demo accounts (password `demo123`): `dispatcher.north`,
`officer.north` (unit N-12), `admin.north`, `dispatcher.south`.

**`dev:mock`** runs `vite --mode mock`. `src/main.tsx` then starts the MSW worker
(`public/mockServiceWorker.js`) and replaces the STOMP connection with an in-memory bus, so live
updates work too. The mock data lives in memory, so a full page reload resets it. A simulated
call taker creates an incident every 90 s so you can see live inserts, row highlights and P1
toasts. MSW needs Service Workers: some embedded browsers block them, and the app then shows an
explanatory message instead of the board. None of the mock code ends up in the production build
(the branch depends on `import.meta.env.MODE`, which is replaced at build time).

**`dev`** proxies `/api` → `http://localhost:8080` and `/ws` → `ws://localhost:8080` (with
`ws: true`). Set `BACKEND_URL` to point elsewhere.

## Structure

```
src/
  api/            fetch wrapper (client.ts), ApiError + problem+json parsing (errors.ts),
                  zod schemas and wire types (types.ts), typed endpoint functions (endpoints.ts),
                  query keys, error-to-message mapping
  auth/           token store (memory + sessionStorage), AuthProvider, RequireAuth, useAuth
  domain/         pure logic: allowed transitions + role checks, filters → query string,
                  client-side filter matching, formatting
  realtime/       ConnectRealtime interface, STOMP implementation, RealtimeProvider,
                  cacheUpdates.ts (patches the query cache), new-row highlights
  features/
    board/        BoardPage, IncidentFilters, IncidentTable, UnitsPanel
    incidents/    IncidentDrawer, NewIncidentDialog, AuditTimeline, form validation
    notifications/NotificationBell
    audit/        AuditLogPage (ADMIN)
    login/        LoginPage
    queries.ts    query hooks (the only way components read server state)
  components/     AppLayout (header), Dialog, MenuButton, chips, toasts, connection indicator
  hooks/          small hooks: debounce, shared clock, dismiss-on-outside-click, external store
  mocks/          seed data, in-memory db + event bus, MSW handlers, mock realtime
  test/           Vitest setup, render helpers, factories
  styles/app.css  design tokens and all styles
```

Tests sit next to the code they cover (`*.test.ts(x)`).

## State management

- **Server state is in TanStack Query, and only there.** There is no Redux-style global store.
  Incidents, units, notifications and audit entries are query cache entries with keys from
  `api/queryKeys.ts`. The few pieces of UI state that cross components (toasts, highlighted
  rows) are tiny external stores read with `useSyncExternalStore`.
- **The incident queue is an infinite query** keyed by the normalised filters. Pages follow the
  server's opaque keyset `nextCursor`. A sentinel element triggers the next page when you
  scroll to it, and a "Load more" button does the same for keyboard users. The search box is
  debounced (300 ms), and `keepPreviousData` stops the table flashing while you change filters.
- **Live updates patch the cache instead of refetching.** `RealtimeProvider` opens one STOMP
  connection per signed-in user (`Authorization` header in CONNECT) and subscribes to
  `/topic/agency.{agencyId}`. Each message goes to `applyLiveMessage` (`realtime/cacheUpdates.ts`):
  - `INCIDENT_CREATED` / `INCIDENT_UPDATED`: `applyIncident` writes the detail entry and visits
    **every cached list**. It replaces the row in place, removes it if it no longer matches that
    list's filters (e.g. closed under "open only"), or inserts it at its sorted position. An
    insert only happens inside the window already loaded: an older row will arrive with "Load
    more", and inserting it early would duplicate it. Updates carrying an older `version` are
    ignored, so out-of-order delivery is safe.
  - `UNIT_UPDATED`: updates the units list and the unit's status chip inside its incident.
  - `NOTIFICATION`: prepends to the bell list. P1 notifications also show a toast.
  - Mutation responses go through the same `applyIncident`/`applyUnit`. Whichever of the
    response or its broadcast echo arrives first, the result is the same.

  Why: a dispatch board is watched by many people at once. Refetching every list on every event
  would multiply load on the server and make rows jump. Patching gives instant, consistent
  updates. As a safety net, after a reconnect the app invalidates all queries, because messages
  sent while it was offline are lost. Refetch on window focus stays on.

- **Reconnects** use exponential backoff (1 s, doubling, capped at 30 s) and read the token
  fresh on every attempt. The header shows Live / Connecting / Reconnecting.

## Auth

- `POST /api/auth/login` returns a JWT. It is kept in memory and mirrored to `sessionStorage`,
  so a reload keeps the session but closing the tab ends it, and other tabs don't share it.
  This suits a shared workstation. After a reload, `GET /api/auth/me` restores the profile.
- The single fetch wrapper (`api/client.ts`) attaches `Authorization: Bearer …` to every call.
  On a 401 from any authenticated call it clears the token and the whole query cache, and the
  router sends the user to the login page with a "session expired" message. Logout does the
  same, so the next user never sees cached data.
- Role-based UI: `domain/transitions.ts` decides what to show. "New incident", status buttons,
  priority and description editing and assignment are for DISPATCHER/ADMIN only. Officers get
  a status menu for their own unit only, and the audit log is for ADMIN only. These checks only
  shape the UI. The server stays the authority, and a 403 shows as "You do not have permission
  to do that" without breaking the screen.

## Error handling

- Every non-2xx response becomes an `ApiError { status, code, detail, errors }`, whatever its
  content type: problem+json, plain JSON, an HTML proxy page or no body. Network failures become
  `status 0, code NETWORK_ERROR`. Successful bodies are checked with zod. A shape mismatch is
  logged and raised as `INVALID_RESPONSE` instead of passing `undefined` to the UI.
- Incident PATCH always sends the newest `version` in the cache.
  - `409 STALE_VERSION` shows "This incident was changed by someone else — reloaded" and
    reloads the incident into every cache. An unsaved description draft is kept so it can be
    re-applied.
  - `409 INVALID_TRANSITION` explains the problem and reloads.
  - `409 UNIT_BUSY` asks the user to pick another unit and refreshes the units list.
- `400` validation `errors` are mapped onto the form fields (`aria-invalid` plus a message).
  The client runs the same rules first (address 3–200, description ≤ 2000, type and priority
  required) to save a round trip.
- Queries don't retry 4xx responses. Server errors are retried twice.

## Accessibility

- Every input has a label. Errors use `aria-invalid` + `aria-describedby`. Live regions are
  used for counts, toasts (P1 toasts are `role="alert"`) and the connection status.
- The modal dialog traps Tab, closes on Escape, focuses its first field and returns focus to
  the button that opened it. The unit status menu follows the WAI-ARIA menu-button pattern
  (arrow keys, Home/End, Escape). The bell panel closes on Escape and on an outside click.
- The incident drawer is a labelled, non-modal `complementary` region, so the board stays
  usable while it is open. It moves focus to its heading, Escape closes it, and focus returns
  to where it was. Rows are clickable, and each incident number is also a real button.
- The dark theme meets WCAG AA contrast. Priority is never shown by colour alone: the badge
  always reads "P1"…"P4". There is a skip link and visible focus rings, and
  `prefers-reduced-motion` turns off the flash and pulse animations.

## Contract notes and assumptions

- `user.unitId`: the contract says an officer "has `unitId`" but leaves it out of the sample
  `user` JSON. The client reads an optional `unitId` (null/absent for non-officers) to find the
  officer's own unit. **The back end needs to include it in `/auth/login` and `/auth/me`.**
- The code for 400 validation errors isn't specified, so the client relies on `errors` being
  present, not on the code.
- `description` may be null or missing on the wire. It is normalised to `""`.
- It is unspecified whether assign/unassign bumps the incident `version`. The client works
  either way because it always uses the incident from the latest response or broadcast.
- When an assigned unit's status changes, the client expects an `INCIDENT_UPDATED` broadcast
  for the incident (the embedded unit status changes). It also patches the embedded chip from
  `UNIT_UPDATED` itself.
- Per-user notifications (unit assigned to an officer) are not broadcast on the agency topic in
  the mock. The bell shows them on its next fetch.
- In the mock, assigning a unit to a CLOSED incident returns `409 INVALID_TRANSITION`.

## What I would do next

- Keep filters and the selected incident in the URL (the selected incident is there already)
  so views can be shared and survive a reload.
- Virtualise the incident table for agencies with thousands of open rows.
- Generate the zod schemas/types from the back end's OpenAPI spec (springdoc) to catch contract
  drift in CI.
- Add a confirmation step and a reason field for closing incidents, plus keyboard shortcuts
  (N = new incident, J/K = move through the queue).
- Add a per-user STOMP queue for personal notifications, a sound alert for P1 (opt-in), and an
  offline banner that blocks edits while disconnected.
- Run Playwright end-to-end tests against the real back end in CI, plus axe accessibility checks.
- Refresh tokens before they expire (8 h tokens are fine for a shift, but a warning would help).
