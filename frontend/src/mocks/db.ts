/**
 * In-memory "back end" used by the MSW handlers: state, DTO mapping and an
 * event bus standing in for the STOMP broker.
 */
import type { AuditEntry, Incident, LiveMessage, Notification, Unit, User } from '../api/types';
import {
  createSeed,
  type MockAudit,
  type MockIncident,
  type MockNotification,
  type MockState,
  type MockUnit,
  type MockUser,
} from './seed';

export let db: MockState = createSeed();

export function resetDb(now?: number): void {
  db = createSeed(now);
}

/* Event bus (the mock "broker") */

type Listener = (agencyId: number, message: LiveMessage) => void;
const listeners = new Set<Listener>();

export const bus = {
  subscribe(listener: Listener): () => void {
    listeners.add(listener);
    return () => listeners.delete(listener);
  },
  /** Delivered asynchronously, like an AFTER_COMMIT event listener. */
  publish(agencyId: number, message: LiveMessage): void {
    setTimeout(() => listeners.forEach((l) => l(agencyId, message)), 0);
  },
};

/* Tokens: "mock.<userId>.<nonce>" (opaque to the client, like a JWT) */

export function issueToken(user: MockUser): string {
  return `mock.${user.id}.${Math.random().toString(36).slice(2, 10)}`;
}

export function userFromToken(token: string | null | undefined): MockUser | undefined {
  const match = /^mock\.(\d+)\.[a-z0-9]+$/.exec(token ?? '');
  return match ? db.users.find((u) => u.id === Number(match[1])) : undefined;
}

/* DTO mapping */

export function toUserDto(user: MockUser): User {
  return {
    id: user.id,
    username: user.username,
    displayName: user.displayName,
    role: user.role,
    agencyId: user.agencyId,
    agencyName: db.agencies.find((a) => a.id === user.agencyId)?.name ?? '',
    unitId: user.unitId,
  };
}

export function incidentNumber(incident: Pick<MockIncident, 'id' | 'createdAt'>): string {
  return `INC-${new Date(incident.createdAt).getUTCFullYear()}-${String(incident.id).padStart(6, '0')}`;
}

export function toIncidentDto(incident: MockIncident): Incident {
  return {
    id: incident.id,
    number: incidentNumber(incident),
    type: incident.type,
    priority: incident.priority,
    status: incident.status,
    address: incident.address,
    description: incident.description,
    createdAt: incident.createdAt,
    updatedAt: incident.updatedAt,
    createdBy: incident.createdBy,
    version: incident.version,
    assignedUnits: incident.unitIds
      .map((id) => db.units.find((u) => u.id === id))
      .filter((u): u is MockUnit => !!u)
      .map((u) => ({ unitId: u.id, callSign: u.callSign, status: u.status })),
  };
}

export function toUnitDto(unit: MockUnit): Unit {
  const incident = unit.incidentId ? db.incidents.find((i) => i.id === unit.incidentId) : undefined;
  return {
    id: unit.id,
    callSign: unit.callSign,
    status: unit.status,
    incidentId: incident?.id ?? null,
    incidentNumber: incident ? incidentNumber(incident) : null,
    updatedAt: unit.updatedAt,
  };
}

export function toAuditDto(entry: MockAudit): AuditEntry {
  const { agencyId: _agencyId, ...rest } = entry;
  return rest;
}

export function toNotificationDto(n: MockNotification): Notification {
  return {
    id: n.id,
    priority: n.priority,
    message: n.message,
    incidentId: n.incidentId,
    createdAt: n.createdAt,
    read: n.read,
  };
}

/* Write helpers shared by handlers */

export function addAudit(entry: Omit<MockAudit, 'id' | 'at'> & { at?: string }): void {
  db.audit.push({ id: db.seq.audit++, at: entry.at ?? new Date().toISOString(), ...entry });
}

export function addNotification(n: Omit<MockNotification, 'id' | 'createdAt' | 'read'>): void {
  const notification: MockNotification = {
    id: db.seq.notification++,
    createdAt: new Date().toISOString(),
    read: false,
    ...n,
  };
  db.notifications.push(notification);
  // A real server would route per-user notifications to a user queue; the mock
  // only broadcasts agency-wide ones on the agency topic.
  if (notification.userId === null) {
    bus.publish(notification.agencyId, {
      type: 'NOTIFICATION',
      payload: toNotificationDto(notification),
    });
  }
}

export function touch(incident: MockIncident): void {
  incident.version += 1;
  incident.updatedAt = new Date().toISOString();
}
