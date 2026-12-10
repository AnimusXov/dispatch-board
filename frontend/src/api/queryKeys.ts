import type { IncidentFilters } from '../domain/filters';

/** Centralised TanStack Query keys, so cache patches and invalidations agree. */
export const queryKeys = {
  me: ['auth', 'me'] as const,
  incidents: {
    all: ['incidents'] as const,
    lists: ['incidents', 'list'] as const,
    list: (filters: IncidentFilters) => ['incidents', 'list', filters] as const,
    detail: (id: number) => ['incidents', 'detail', id] as const,
    audit: (id: number) => ['incidents', 'audit', id] as const,
  },
  units: ['units'] as const,
  notifications: ['notifications'] as const,
  auditLog: ['audit-log'] as const,
};
