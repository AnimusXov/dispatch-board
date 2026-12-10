import type { Incident, Notification, Page, Unit } from '../api/types';
import type { IncidentPages } from '../realtime/cacheUpdates';

let seq = 1000;

export function makeIncident(overrides: Partial<Incident> = {}): Incident {
  const id = overrides.id ?? seq++;
  return {
    id,
    number: `INC-2026-${String(id).padStart(6, '0')}`,
    type: 'FIRE',
    priority: 'P1',
    status: 'NEW',
    address: '5 Mill Road',
    description: 'Smoke from roof',
    createdAt: '2026-12-10T14:00:00.000Z',
    updatedAt: '2026-12-10T14:00:00.000Z',
    createdBy: 'dispatcher.north',
    version: 0,
    assignedUnits: [],
    ...overrides,
  };
}

export function makeUnit(overrides: Partial<Unit> = {}): Unit {
  return {
    id: 5,
    callSign: 'N-15',
    status: 'AVAILABLE',
    incidentId: null,
    incidentNumber: null,
    updatedAt: '2026-12-10T14:00:00.000Z',
    ...overrides,
  };
}

export function makeNotification(overrides: Partial<Notification> = {}): Notification {
  return {
    id: 900,
    priority: 'P1',
    message: 'P1 FIRE at 5 Mill Road',
    incidentId: 123,
    createdAt: '2026-12-10T14:00:00.000Z',
    read: false,
    ...overrides,
  };
}

export function pagesOf(...pages: Page<Incident>[]): IncidentPages {
  return { pages, pageParams: pages.map((_, i) => (i === 0 ? null : `c${i}`)) };
}
