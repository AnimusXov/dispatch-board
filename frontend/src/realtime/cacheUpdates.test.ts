import { describe, expect, it, vi } from 'vitest';
import { queryKeys } from '../api/queryKeys';
import type { Incident, Notification, Unit } from '../api/types';
import { DEFAULT_FILTERS, type IncidentFilters } from '../domain/filters';
import { createTestQueryClient } from '../test/utils';
import { makeIncident, makeNotification, makeUnit, pagesOf } from '../test/factories';
import { applyLiveMessage, upsertIncidentInPages, type IncidentPages } from './cacheUpdates';

const ALL: IncidentFilters = { statuses: [], priorities: [], types: [], q: '' };
const at = (minute: number) => `2026-12-10T14:${String(minute).padStart(2, '0')}:00.000Z`;
const ids = (data: IncidentPages | undefined) =>
  data?.pages.flatMap((p) => p.items.map((i) => i.id));

describe('upsertIncidentInPages', () => {
  const a = makeIncident({ id: 1, createdAt: at(30) });
  const b = makeIncident({ id: 2, createdAt: at(20) });
  const c = makeIncident({ id: 3, createdAt: at(10) });

  it('prepends a newer incident to the first page', () => {
    const data = pagesOf({ items: [a, b], nextCursor: null });
    const fresh = makeIncident({ id: 9, createdAt: at(40) });
    expect(ids(upsertIncidentInPages(data, fresh, ALL))).toEqual([9, 1, 2]);
  });

  it('inserts in sort order inside the loaded window', () => {
    const data = pagesOf({ items: [a], nextCursor: 'x' }, { items: [c], nextCursor: 'y' });
    const middle = makeIncident({ id: 7, createdAt: at(15) });
    expect(ids(upsertIncidentInPages(data, middle, ALL))).toEqual([1, 7, 3]);
  });

  it('does not insert rows older than the loaded window (Load more will bring them)', () => {
    const data = pagesOf({ items: [a, b], nextCursor: 'more' });
    const old = makeIncident({ id: 8, createdAt: at(1) });
    expect(upsertIncidentInPages(data, old, ALL)).toBe(data);
  });

  it('appends old rows when everything is already loaded', () => {
    const data = pagesOf({ items: [a, b], nextCursor: null });
    const old = makeIncident({ id: 8, createdAt: at(1) });
    expect(ids(upsertIncidentInPages(data, old, ALL))).toEqual([1, 2, 8]);
  });

  it('replaces in place and never duplicates', () => {
    const data = pagesOf({ items: [a, b], nextCursor: null });
    const updated = { ...b, priority: 'P3' as const, version: 1 };
    const next = upsertIncidentInPages(data, updated, ALL);
    expect(ids(next)).toEqual([1, 2]);
    expect(next.pages[0]!.items[1]!.priority).toBe('P3');
  });

  it('removes an incident that no longer matches the filters', () => {
    const data = pagesOf({ items: [a, b], nextCursor: null });
    const closed = { ...a, status: 'CLOSED' as const, version: 1 };
    expect(ids(upsertIncidentInPages(data, closed, DEFAULT_FILTERS))).toEqual([2]);
  });

  it('ignores an out-of-order (older version) update', () => {
    const current = { ...a, version: 5 };
    const data = pagesOf({ items: [current], nextCursor: null });
    expect(upsertIncidentInPages(data, { ...a, version: 4, status: 'CLOSED' }, ALL)).toBe(data);
  });

  it('skips incidents that do not match', () => {
    const data = pagesOf({ items: [a], nextCursor: null });
    const p4 = makeIncident({ id: 11, priority: 'P4', createdAt: at(50) });
    expect(upsertIncidentInPages(data, p4, { ...ALL, priorities: ['P1'] })).toBe(data);
  });
});

describe('applyLiveMessage', () => {
  function seed() {
    const queryClient = createTestQueryClient();
    const openKey = queryKeys.incidents.list(DEFAULT_FILTERS);
    const p1Key = queryKeys.incidents.list({ ...ALL, priorities: ['P1'] });
    const existing = makeIncident({
      id: 50,
      priority: 'P2',
      status: 'DISPATCHED',
      createdAt: at(5),
      version: 2,
      assignedUnits: [{ unitId: 5, callSign: 'N-15', status: 'EN_ROUTE' }],
    });
    queryClient.setQueryData(openKey, pagesOf({ items: [existing], nextCursor: null }));
    queryClient.setQueryData(p1Key, pagesOf({ items: [], nextCursor: null }));
    queryClient.setQueryData<Unit[]>(queryKeys.units, [
      makeUnit({ id: 5, callSign: 'N-15', status: 'EN_ROUTE', incidentId: 50 }),
      makeUnit({ id: 6, callSign: 'N-16' }),
    ]);
    queryClient.setQueryData<Notification[]>(queryKeys.notifications, []);
    return { queryClient, openKey, p1Key, existing };
  }

  it('INCIDENT_CREATED adds the incident to every matching list and calls the hook', () => {
    const { queryClient, openKey, p1Key } = seed();
    const onIncidentCreated = vi.fn();
    const created = makeIncident({ id: 77, priority: 'P1', createdAt: at(45) });

    applyLiveMessage(
      queryClient,
      { type: 'INCIDENT_CREATED', payload: created },
      { onIncidentCreated },
    );

    expect(ids(queryClient.getQueryData(openKey))).toEqual([77, 50]);
    expect(ids(queryClient.getQueryData(p1Key))).toEqual([77]);
    expect(queryClient.getQueryData(queryKeys.incidents.detail(77))).toEqual(created);
    expect(onIncidentCreated).toHaveBeenCalledWith(created);
  });

  it('INCIDENT_UPDATED to CLOSED drops it from the open list', () => {
    const { queryClient, openKey, existing } = seed();
    applyLiveMessage(queryClient, {
      type: 'INCIDENT_UPDATED',
      payload: { ...existing, status: 'CLOSED', version: 3, assignedUnits: [] },
    });
    expect(ids(queryClient.getQueryData(openKey))).toEqual([]);
    expect(queryClient.getQueryData<Incident>(queryKeys.incidents.detail(50))?.status).toBe(
      'CLOSED',
    );
  });

  it('UNIT_UPDATED patches the units list and the embedded unit status', () => {
    const { queryClient, openKey } = seed();
    applyLiveMessage(queryClient, {
      type: 'UNIT_UPDATED',
      payload: makeUnit({
        id: 5,
        callSign: 'N-15',
        status: 'ON_SCENE',
        incidentId: 50,
        updatedAt: at(50),
      }),
    });
    const units = queryClient.getQueryData<Unit[]>(queryKeys.units);
    expect(units?.find((u) => u.id === 5)?.status).toBe('ON_SCENE');
    const list = queryClient.getQueryData<IncidentPages>(openKey);
    expect(list?.pages[0]!.items[0]!.assignedUnits[0]!.status).toBe('ON_SCENE');
  });

  it('NOTIFICATION prepends once and calls the hook', () => {
    const { queryClient } = seed();
    const onNotification = vi.fn();
    const n = makeNotification();
    applyLiveMessage(queryClient, { type: 'NOTIFICATION', payload: n }, { onNotification });
    applyLiveMessage(queryClient, { type: 'NOTIFICATION', payload: n }, { onNotification });
    expect(queryClient.getQueryData<Notification[]>(queryKeys.notifications)).toEqual([n]);
    expect(onNotification).toHaveBeenCalledTimes(2);
  });
});
