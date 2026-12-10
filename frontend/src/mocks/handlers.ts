/**
 * MSW request handlers implementing docs/api-contract.md against the in-memory
 * db. Used by `npm run dev:mock` (browser) and by the test suite (node).
 */
import { delay, http, HttpResponse } from 'msw';
import {
  INCIDENT_STATUSES,
  INCIDENT_TYPES,
  PRIORITIES,
  UNIT_STATUSES,
  type IncidentStatus,
  type IncidentType,
  type Priority,
  type UnitStatus,
} from '../api/types';
import { canTransition } from '../domain/transitions';
import {
  addAudit,
  addNotification,
  bus,
  db,
  issueToken,
  toAuditDto,
  toIncidentDto,
  toNotificationDto,
  toUnitDto,
  toUserDto,
  touch,
  userFromToken,
} from './db';
import type { MockIncident, MockUnit, MockUser } from './seed';

/* Helpers */

function problem(
  status: number,
  title: string,
  detail: string,
  code?: string,
  errors?: Record<string, string>,
) {
  return HttpResponse.json(
    {
      type: 'about:blank',
      title,
      status,
      detail,
      ...(code && { code }),
      ...(errors && { errors }),
    },
    { status, headers: { 'Content-Type': 'application/problem+json' } },
  );
}

const unauthorized = () => problem(401, 'Unauthorized', 'Full authentication is required.');
const forbidden = () => problem(403, 'Forbidden', 'You are not allowed to do that.', 'FORBIDDEN');
const notFound = (what = 'Resource') =>
  problem(404, 'Not Found', `${what} not found.`, 'NOT_FOUND');

function currentUser(request: Request): MockUser | undefined {
  const header = request.headers.get('Authorization') ?? '';
  return userFromToken(header.startsWith('Bearer ') ? header.slice(7) : null);
}

const managesIncidents = (u: MockUser) => u.role === 'DISPATCHER' || u.role === 'ADMIN';

function findIncident(user: MockUser, rawId: string | readonly string[] | undefined) {
  const id = Number(rawId);
  return db.incidents.find((i) => i.id === id && i.agencyId === user.agencyId);
}

function findUnit(user: MockUser, id: unknown) {
  return db.units.find((u) => u.id === Number(id) && u.agencyId === user.agencyId);
}

const encodeCursor = (parts: (string | number)[]) => btoa(parts.join('|'));
function decodeCursor(cursor: string | null): string[] | null {
  if (!cursor) return null;
  try {
    return atob(cursor).split('|');
  } catch {
    return null;
  }
}

function parseList<T extends string>(raw: string | null, allowed: readonly T[]): T[] {
  if (!raw) return [];
  return raw
    .split(',')
    .map((s) => s.trim())
    .filter((s): s is T => (allowed as readonly string[]).includes(s));
}

function clampSize(raw: string | null, fallback: number): number {
  const n = Number(raw ?? fallback);
  return Number.isFinite(n) ? Math.min(200, Math.max(1, Math.floor(n))) : fallback;
}

function publishIncident(incident: MockIncident, type: 'INCIDENT_CREATED' | 'INCIDENT_UPDATED') {
  bus.publish(incident.agencyId, { type, payload: toIncidentDto(incident) });
}
function publishUnit(unit: MockUnit) {
  bus.publish(unit.agencyId, { type: 'UNIT_UPDATED', payload: toUnitDto(unit) });
}

/* Domain operations (also used by the demo activity simulator) */

export interface CreateIncidentInput {
  type?: unknown;
  priority?: unknown;
  address?: unknown;
  description?: unknown;
}

export function validateCreate(body: CreateIncidentInput): Record<string, string> {
  const errors: Record<string, string> = {};
  if (!INCIDENT_TYPES.includes(body.type as IncidentType)) errors.type = 'must not be null';
  if (!PRIORITIES.includes(body.priority as Priority)) errors.priority = 'must not be null';
  const address = typeof body.address === 'string' ? body.address.trim() : '';
  if (address.length < 3 || address.length > 200) errors.address = 'size must be between 3 and 200';
  if (typeof body.description === 'string' && body.description.length > 2000)
    errors.description = 'size must be between 0 and 2000';
  return errors;
}

export function createIncident(
  actor: string,
  agencyId: number,
  body: { type: IncidentType; priority: Priority; address: string; description: string },
): MockIncident {
  const now = new Date().toISOString();
  const incident: MockIncident = {
    id: db.seq.incident++,
    agencyId,
    type: body.type,
    priority: body.priority,
    status: 'NEW',
    address: body.address.trim(),
    description: body.description ?? '',
    createdAt: now,
    updatedAt: now,
    createdBy: actor,
    version: 0,
    unitIds: [],
  };
  db.incidents.push(incident);
  addAudit({
    agencyId,
    actor,
    action: 'INCIDENT_CREATED',
    entityType: 'INCIDENT',
    entityId: incident.id,
    details: `priority=${incident.priority} type=${incident.type}`,
  });
  publishIncident(incident, 'INCIDENT_CREATED');
  if (incident.priority === 'P1' || incident.priority === 'P2') {
    addNotification({
      agencyId,
      userId: null,
      priority: incident.priority,
      message: `${incident.priority} ${incident.type} at ${incident.address}`,
      incidentId: incident.id,
    });
  }
  return incident;
}

function releaseUnit(unit: MockUnit) {
  unit.status = 'AVAILABLE';
  unit.incidentId = null;
  unit.updatedAt = new Date().toISOString();
  publishUnit(unit);
}

/* Handlers */

export const handlers = [
  http.post('/api/auth/login', async ({ request }) => {
    await delay();
    const body = (await request.json().catch(() => ({}))) as {
      username?: string;
      password?: string;
    };
    const user = db.users.find((u) => u.username === body.username?.trim());
    if (!user || user.password !== body.password) {
      return problem(401, 'Unauthorized', 'Invalid username or password.', 'BAD_CREDENTIALS');
    }
    return HttpResponse.json({ token: issueToken(user), user: toUserDto(user) });
  }),

  http.get('/api/auth/me', ({ request }) => {
    const user = currentUser(request);
    return user ? HttpResponse.json(toUserDto(user)) : unauthorized();
  }),

  http.get('/api/incidents', async ({ request }) => {
    await delay();
    const user = currentUser(request);
    if (!user) return unauthorized();
    const url = new URL(request.url);
    const statuses = parseList(url.searchParams.get('status'), INCIDENT_STATUSES);
    const priorities = parseList(url.searchParams.get('priority'), PRIORITIES);
    const types = parseList(url.searchParams.get('type'), INCIDENT_TYPES);
    const q = (url.searchParams.get('q') ?? '').trim().toLowerCase();
    const size = clampSize(url.searchParams.get('size'), 50);
    const cursor = decodeCursor(url.searchParams.get('cursor'));

    let rows = db.incidents
      .filter((i) => i.agencyId === user.agencyId)
      .filter((i) => statuses.length === 0 || statuses.includes(i.status))
      .filter((i) => priorities.length === 0 || priorities.includes(i.priority))
      .filter((i) => types.length === 0 || types.includes(i.type))
      .filter((i) => !q || `${i.address}\n${i.description}`.toLowerCase().includes(q))
      .sort((a, b) => b.createdAt.localeCompare(a.createdAt) || b.id - a.id);

    if (cursor) {
      const [at = '', rawId = '0'] = cursor;
      const cursorId = Number(rawId);
      rows = rows.filter((i) => i.createdAt < at || (i.createdAt === at && i.id < cursorId));
    }
    const items = rows.slice(0, size);
    const last = items[items.length - 1];
    const nextCursor = rows.length > size && last ? encodeCursor([last.createdAt, last.id]) : null;
    return HttpResponse.json({ items: items.map(toIncidentDto), nextCursor });
  }),

  http.get('/api/incidents/:id', ({ request, params }) => {
    const user = currentUser(request);
    if (!user) return unauthorized();
    const incident = findIncident(user, params.id);
    return incident ? HttpResponse.json(toIncidentDto(incident)) : notFound('Incident');
  }),

  http.post('/api/incidents', async ({ request }) => {
    await delay();
    const user = currentUser(request);
    if (!user) return unauthorized();
    if (!managesIncidents(user)) return forbidden();
    const body = (await request.json().catch(() => ({}))) as CreateIncidentInput;
    const errors = validateCreate(body);
    if (Object.keys(errors).length > 0) {
      return problem(400, 'Bad Request', 'Validation failed.', 'VALIDATION_FAILED', errors);
    }
    const incident = createIncident(user.username, user.agencyId, {
      type: body.type as IncidentType,
      priority: body.priority as Priority,
      address: body.address as string,
      description: typeof body.description === 'string' ? body.description : '',
    });
    return HttpResponse.json(toIncidentDto(incident), {
      status: 201,
      headers: { Location: `/api/incidents/${incident.id}` },
    });
  }),

  http.patch('/api/incidents/:id', async ({ request, params }) => {
    await delay();
    const user = currentUser(request);
    if (!user) return unauthorized();
    if (!managesIncidents(user)) return forbidden();
    const incident = findIncident(user, params.id);
    if (!incident) return notFound('Incident');
    const body = (await request.json().catch(() => ({}))) as {
      status?: IncidentStatus;
      priority?: Priority;
      description?: string;
      version?: number;
    };

    const errors: Record<string, string> = {};
    if (typeof body.version !== 'number') errors.version = 'must not be null';
    if (body.status !== undefined && !INCIDENT_STATUSES.includes(body.status))
      errors.status = 'invalid value';
    if (body.priority !== undefined && !PRIORITIES.includes(body.priority))
      errors.priority = 'invalid value';
    if (body.description !== undefined && body.description.length > 2000)
      errors.description = 'size must be between 0 and 2000';
    if (Object.keys(errors).length > 0) {
      return problem(400, 'Bad Request', 'Validation failed.', 'VALIDATION_FAILED', errors);
    }
    if (body.version !== incident.version) {
      return problem(409, 'Conflict', 'Incident was changed by someone else', 'STALE_VERSION');
    }
    if (
      body.status !== undefined &&
      body.status !== incident.status &&
      !canTransition(incident.status, body.status)
    ) {
      return problem(
        409,
        'Conflict',
        `Cannot change status from ${incident.status} to ${body.status}`,
        'INVALID_TRANSITION',
      );
    }

    const changes: string[] = [];
    if (body.priority !== undefined && body.priority !== incident.priority) {
      changes.push(`priority=${incident.priority}->${body.priority}`);
      incident.priority = body.priority;
    }
    if (body.description !== undefined && body.description !== incident.description) {
      changes.push('description');
      incident.description = body.description;
    }
    if (changes.length > 0) {
      addAudit({
        agencyId: user.agencyId,
        actor: user.username,
        action: 'INCIDENT_UPDATED',
        entityType: 'INCIDENT',
        entityId: incident.id,
        details: changes.join(' '),
      });
    }
    let statusChanged = false;
    if (body.status !== undefined && body.status !== incident.status) {
      addAudit({
        agencyId: user.agencyId,
        actor: user.username,
        action: 'STATUS_CHANGED',
        entityType: 'INCIDENT',
        entityId: incident.id,
        details: `${incident.status} -> ${body.status}`,
      });
      incident.status = body.status;
      statusChanged = true;
      if (body.status === 'CLOSED') {
        for (const unitId of incident.unitIds) {
          const unit = db.units.find((u) => u.id === unitId);
          if (unit) releaseUnit(unit);
        }
        incident.unitIds = [];
        addNotification({
          agencyId: user.agencyId,
          userId: null,
          priority: incident.priority,
          message: `Closed: ${incident.type} at ${incident.address}`,
          incidentId: incident.id,
        });
      }
    }
    if (changes.length > 0 || statusChanged) {
      touch(incident);
      publishIncident(incident, 'INCIDENT_UPDATED');
    }
    return HttpResponse.json(toIncidentDto(incident));
  }),

  http.post('/api/incidents/:id/assignments', async ({ request, params }) => {
    await delay();
    const user = currentUser(request);
    if (!user) return unauthorized();
    if (!managesIncidents(user)) return forbidden();
    const incident = findIncident(user, params.id);
    if (!incident) return notFound('Incident');
    const body = (await request.json().catch(() => ({}))) as { unitId?: number };
    const unit = findUnit(user, body.unitId);
    if (!unit) return notFound('Unit');
    if (incident.status === 'CLOSED') {
      return problem(409, 'Conflict', 'Incident is closed.', 'INVALID_TRANSITION');
    }
    if (unit.status !== 'AVAILABLE') {
      return problem(409, 'Conflict', `Unit ${unit.callSign} is not available.`, 'UNIT_BUSY');
    }
    unit.status = 'EN_ROUTE';
    unit.incidentId = incident.id;
    unit.updatedAt = new Date().toISOString();
    incident.unitIds.push(unit.id);
    addAudit({
      agencyId: user.agencyId,
      actor: user.username,
      action: 'UNIT_ASSIGNED',
      entityType: 'INCIDENT',
      entityId: incident.id,
      details: `unit=${unit.callSign}`,
    });
    if (incident.status === 'NEW') {
      incident.status = 'DISPATCHED';
      addAudit({
        agencyId: user.agencyId,
        actor: user.username,
        action: 'STATUS_CHANGED',
        entityType: 'INCIDENT',
        entityId: incident.id,
        details: 'NEW -> DISPATCHED',
      });
    }
    touch(incident);
    publishUnit(unit);
    publishIncident(incident, 'INCIDENT_UPDATED');
    const officer = db.users.find((u) => u.unitId === unit.id);
    if (officer) {
      addNotification({
        agencyId: user.agencyId,
        userId: officer.id,
        priority: incident.priority,
        message: `${unit.callSign} assigned: ${incident.type} at ${incident.address}`,
        incidentId: incident.id,
      });
    }
    return HttpResponse.json(toIncidentDto(incident));
  }),

  http.delete('/api/incidents/:id/assignments/:unitId', async ({ request, params }) => {
    await delay();
    const user = currentUser(request);
    if (!user) return unauthorized();
    if (!managesIncidents(user)) return forbidden();
    const incident = findIncident(user, params.id);
    if (!incident) return notFound('Incident');
    const unit = findUnit(user, params.unitId);
    if (!unit || !incident.unitIds.includes(unit.id)) return notFound('Assignment');
    incident.unitIds = incident.unitIds.filter((id) => id !== unit.id);
    releaseUnit(unit);
    addAudit({
      agencyId: user.agencyId,
      actor: user.username,
      action: 'UNIT_UNASSIGNED',
      entityType: 'INCIDENT',
      entityId: incident.id,
      details: `unit=${unit.callSign}`,
    });
    touch(incident);
    publishIncident(incident, 'INCIDENT_UPDATED');
    return HttpResponse.json(toIncidentDto(incident));
  }),

  http.get('/api/incidents/:id/audit', ({ request, params }) => {
    const user = currentUser(request);
    if (!user) return unauthorized();
    const incident = findIncident(user, params.id);
    if (!incident) return notFound('Incident');
    const entries = db.audit
      .filter((a) => a.entityType === 'INCIDENT' && a.entityId === incident.id)
      .sort((a, b) => a.at.localeCompare(b.at) || a.id - b.id)
      .map(toAuditDto);
    return HttpResponse.json(entries);
  }),

  http.get('/api/units', async ({ request }) => {
    await delay();
    const user = currentUser(request);
    if (!user) return unauthorized();
    const units = db.units
      .filter((u) => u.agencyId === user.agencyId)
      .sort((a, b) => a.callSign.localeCompare(b.callSign))
      .map(toUnitDto);
    return HttpResponse.json(units);
  }),

  http.patch('/api/units/:id/status', async ({ request, params }) => {
    await delay();
    const user = currentUser(request);
    if (!user) return unauthorized();
    const unit = findUnit(user, params.id);
    if (!unit) return notFound('Unit');
    if (!managesIncidents(user) && user.unitId !== unit.id) return forbidden();
    const body = (await request.json().catch(() => ({}))) as { status?: UnitStatus };
    if (!body.status || !UNIT_STATUSES.includes(body.status)) {
      return problem(400, 'Bad Request', 'Validation failed.', 'VALIDATION_FAILED', {
        status: 'must not be null',
      });
    }
    if (body.status !== unit.status) {
      addAudit({
        agencyId: user.agencyId,
        actor: user.username,
        action: 'UNIT_STATUS_CHANGED',
        entityType: 'UNIT',
        entityId: unit.id,
        details: `${unit.callSign} ${unit.status} -> ${body.status}`,
      });
      unit.status = body.status;
      unit.updatedAt = new Date().toISOString();
      publishUnit(unit);
      const incident = unit.incidentId
        ? db.incidents.find((i) => i.id === unit.incidentId)
        : undefined;
      if (incident) {
        if (body.status === 'ON_SCENE' && incident.status === 'DISPATCHED') {
          addAudit({
            agencyId: user.agencyId,
            actor: user.username,
            action: 'STATUS_CHANGED',
            entityType: 'INCIDENT',
            entityId: incident.id,
            details: 'DISPATCHED -> ON_SCENE',
          });
          incident.status = 'ON_SCENE';
          touch(incident);
        }
        // The incident embeds its units' statuses, so it changes either way.
        publishIncident(incident, 'INCIDENT_UPDATED');
      }
    }
    return HttpResponse.json(toUnitDto(unit));
  }),

  http.get('/api/audit', async ({ request }) => {
    await delay();
    const user = currentUser(request);
    if (!user) return unauthorized();
    if (user.role !== 'ADMIN') return forbidden();
    const url = new URL(request.url);
    const size = clampSize(url.searchParams.get('size'), 50);
    const cursor = decodeCursor(url.searchParams.get('cursor'));
    let rows = db.audit
      .filter((a) => a.agencyId === user.agencyId)
      .sort((a, b) => b.at.localeCompare(a.at) || b.id - a.id);
    if (cursor) {
      const [at = '', rawId = '0'] = cursor;
      rows = rows.filter((a) => a.at < at || (a.at === at && a.id < Number(rawId)));
    }
    const items = rows.slice(0, size);
    const last = items[items.length - 1];
    return HttpResponse.json({
      items: items.map(toAuditDto),
      nextCursor: rows.length > size && last ? encodeCursor([last.at, last.id]) : null,
    });
  }),

  http.get('/api/notifications', ({ request }) => {
    const user = currentUser(request);
    if (!user) return unauthorized();
    const unreadOnly = new URL(request.url).searchParams.get('unreadOnly') === 'true';
    const items = db.notifications
      .filter((n) => n.agencyId === user.agencyId && (n.userId === null || n.userId === user.id))
      .filter((n) => !unreadOnly || !n.read)
      .sort((a, b) => b.createdAt.localeCompare(a.createdAt) || b.id - a.id)
      .slice(0, 50)
      .map(toNotificationDto);
    return HttpResponse.json(items);
  }),

  http.post('/api/notifications/:id/read', ({ request, params }) => {
    const user = currentUser(request);
    if (!user) return unauthorized();
    const n = db.notifications.find(
      (x) => x.id === Number(params.id) && x.agencyId === user.agencyId,
    );
    if (!n) return notFound('Notification');
    n.read = true;
    return new HttpResponse(null, { status: 204 });
  }),
];
