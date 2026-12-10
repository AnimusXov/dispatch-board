/**
 * Pure-ish functions that patch the TanStack Query cache with a fresh entity.
 * Used both for live STOMP messages and for mutation responses, so the board
 * converges on the same state whichever arrives first.
 */
import type { InfiniteData, QueryClient, QueryKey } from '@tanstack/react-query';
import { queryKeys } from '../api/queryKeys';
import type { Incident, LiveMessage, Notification, Page, Unit } from '../api/types';
import { matchesFilters, type IncidentFilters } from '../domain/filters';

export type IncidentPages = InfiniteData<Page<Incident>, string | null>;

const MAX_NOTIFICATIONS = 50;

/** Board order: createdAt DESC, id DESC (same as the server). Negative = a first. */
function compareIncidents(a: Incident, b: Incident): number {
  const byTime = Date.parse(b.createdAt) - Date.parse(a.createdAt);
  return byTime !== 0 ? byTime : b.id - a.id;
}

/**
 * Returns new pages with `incident` inserted, replaced or removed according to
 * the list's filters. Returns the same reference when nothing changes.
 */
export function upsertIncidentInPages(
  data: IncidentPages,
  incident: Incident,
  filters: IncidentFilters,
): IncidentPages {
  const matches = matchesFilters(incident, filters);

  // 1. Already in the list: replace or drop it.
  for (let p = 0; p < data.pages.length; p++) {
    const page = data.pages[p]!;
    const index = page.items.findIndex((i) => i.id === incident.id);
    if (index === -1) continue;
    const existing = page.items[index]!;
    if (existing.version > incident.version) return data; // out-of-order message
    const items = matches
      ? page.items.map((i, k) => (k === index ? incident : i))
      : page.items.filter((_, k) => k !== index);
    return { ...data, pages: data.pages.map((pg, k) => (k === p ? { ...pg, items } : pg)) };
  }

  if (!matches || data.pages.length === 0) return data;

  // 2. New to this list: insert at its sorted position, but only inside the
  // window already loaded. Anything older than the last loaded row will come
  // with "Load more" from the server, so inserting it would cause a duplicate.
  for (let p = 0; p < data.pages.length; p++) {
    const page = data.pages[p]!;
    const index = page.items.findIndex((i) => compareIncidents(incident, i) < 0);
    if (index !== -1) {
      const items = [...page.items.slice(0, index), incident, ...page.items.slice(index)];
      return { ...data, pages: data.pages.map((pg, k) => (k === p ? { ...pg, items } : pg)) };
    }
  }
  const lastIndex = data.pages.length - 1;
  const lastPage = data.pages[lastIndex]!;
  if (lastPage.nextCursor === null) {
    const items = [...lastPage.items, incident];
    return {
      ...data,
      pages: data.pages.map((pg, k) => (k === lastIndex ? { ...pg, items } : pg)),
    };
  }
  return data;
}

function filtersFromKey(key: QueryKey): IncidentFilters | undefined {
  const filters = key[2];
  return filters && typeof filters === 'object' ? (filters as IncidentFilters) : undefined;
}

/** Puts an incident into the detail cache and every cached incident list. */
export function applyIncident(queryClient: QueryClient, incident: Incident): void {
  queryClient.setQueryData<Incident>(queryKeys.incidents.detail(incident.id), (old) =>
    old && old.version > incident.version ? old : incident,
  );

  for (const [key, data] of queryClient.getQueriesData<IncidentPages>({
    queryKey: queryKeys.incidents.lists,
  })) {
    const filters = filtersFromKey(key);
    if (!data || !filters) continue;
    const next = upsertIncidentInPages(data, incident, filters);
    if (next !== data) queryClient.setQueryData(key, next);
  }

  // The audit trail lives on the server; refetch it if a drawer is showing it.
  void queryClient.invalidateQueries({ queryKey: queryKeys.incidents.audit(incident.id) });
}

function patchAssignedUnit(incident: Incident, unit: Unit): Incident {
  if (unit.incidentId !== incident.id) return incident;
  if (!incident.assignedUnits.some((a) => a.unitId === unit.id && a.status !== unit.status)) {
    return incident;
  }
  return {
    ...incident,
    assignedUnits: incident.assignedUnits.map((a) =>
      a.unitId === unit.id ? { ...a, status: unit.status } : a,
    ),
  };
}

/** Updates the units list and the unit's status chip inside its incident. */
export function applyUnit(queryClient: QueryClient, unit: Unit): void {
  queryClient.setQueryData<Unit[]>(queryKeys.units, (old) => {
    if (!old) return old;
    const existing = old.find((u) => u.id === unit.id);
    if (!existing) {
      return [...old, unit].sort((a, b) => a.callSign.localeCompare(b.callSign));
    }
    if (Date.parse(existing.updatedAt) > Date.parse(unit.updatedAt)) return old;
    return old.map((u) => (u.id === unit.id ? unit : u));
  });

  if (unit.incidentId == null) return;
  queryClient.setQueryData<Incident>(queryKeys.incidents.detail(unit.incidentId), (old) =>
    old ? patchAssignedUnit(old, unit) : old,
  );
  for (const [key, data] of queryClient.getQueriesData<IncidentPages>({
    queryKey: queryKeys.incidents.lists,
  })) {
    if (!data) continue;
    let changed = false;
    const pages = data.pages.map((page) => {
      const items = page.items.map((i) => {
        const patched = patchAssignedUnit(i, unit);
        if (patched !== i) changed = true;
        return patched;
      });
      return changed ? { ...page, items } : page;
    });
    if (changed) queryClient.setQueryData(key, { ...data, pages });
  }
}

export function applyNotification(queryClient: QueryClient, notification: Notification): void {
  queryClient.setQueryData<Notification[]>(queryKeys.notifications, (old) => {
    if (!old) return [notification];
    if (old.some((n) => n.id === notification.id)) {
      return old.map((n) => (n.id === notification.id ? notification : n));
    }
    return [notification, ...old].slice(0, MAX_NOTIFICATIONS);
  });
}

export interface LiveMessageHooks {
  onIncidentCreated?: (incident: Incident) => void;
  onNotification?: (notification: Notification) => void;
}

/** Entry point for every message received on /topic/agency.{agencyId}. */
export function applyLiveMessage(
  queryClient: QueryClient,
  message: LiveMessage,
  hooks: LiveMessageHooks = {},
): void {
  switch (message.type) {
    case 'INCIDENT_CREATED':
      applyIncident(queryClient, message.payload);
      hooks.onIncidentCreated?.(message.payload);
      break;
    case 'INCIDENT_UPDATED':
      applyIncident(queryClient, message.payload);
      break;
    case 'UNIT_UPDATED':
      applyUnit(queryClient, message.payload);
      break;
    case 'NOTIFICATION':
      applyNotification(queryClient, message.payload);
      hooks.onNotification?.(message.payload);
      break;
  }
}
