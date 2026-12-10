import type { IncidentStatus, IncidentType, Priority } from '../api/types';

export interface IncidentFilters {
  statuses: IncidentStatus[];
  priorities: Priority[];
  types: IncidentType[];
  q: string;
}

/** Open incidents: what a dispatcher watches by default. */
export const DEFAULT_FILTERS: IncidentFilters = {
  statuses: ['NEW', 'DISPATCHED', 'ON_SCENE'],
  priorities: [],
  types: [],
  q: '',
};

export const PAGE_SIZE = 50;

/**
 * Builds the query string for GET /api/incidents. Empty filters are omitted,
 * lists are comma-separated (as the contract specifies) and values are sorted
 * so equal filters always produce equal strings (stable cache keys).
 */
export function buildIncidentQuery(
  filters: IncidentFilters,
  cursor?: string | null,
  size: number = PAGE_SIZE,
): string {
  const parts: string[] = [];
  const list = (key: string, values: readonly string[]) => {
    if (values.length > 0) {
      parts.push(`${key}=${[...new Set(values)].sort().map(encodeURIComponent).join(',')}`);
    }
  };
  list('status', filters.statuses);
  list('priority', filters.priorities);
  list('type', filters.types);
  const q = filters.q.trim();
  if (q) parts.push(`q=${encodeURIComponent(q)}`);
  if (cursor) parts.push(`cursor=${encodeURIComponent(cursor)}`);
  parts.push(`size=${size}`);
  return parts.join('&');
}

/** Normalises filters so that equivalent selections share one cache entry. */
export function normalizeFilters(filters: IncidentFilters): IncidentFilters {
  return {
    statuses: [...new Set(filters.statuses)].sort(),
    priorities: [...new Set(filters.priorities)].sort(),
    types: [...new Set(filters.types)].sort(),
    q: filters.q.trim(),
  };
}

/**
 * Client-side mirror of the server's filter semantics. Used to decide whether a
 * live-pushed incident belongs in a cached list.
 */
export function matchesFilters(
  incident: {
    status: IncidentStatus;
    priority: Priority;
    type: IncidentType;
    address: string;
    description: string;
  },
  filters: IncidentFilters,
): boolean {
  if (filters.statuses.length > 0 && !filters.statuses.includes(incident.status)) return false;
  if (filters.priorities.length > 0 && !filters.priorities.includes(incident.priority))
    return false;
  if (filters.types.length > 0 && !filters.types.includes(incident.type)) return false;
  const q = filters.q.trim().toLowerCase();
  if (q) {
    const haystack = `${incident.address}\n${incident.description}`.toLowerCase();
    if (!haystack.includes(q)) return false;
  }
  return true;
}
