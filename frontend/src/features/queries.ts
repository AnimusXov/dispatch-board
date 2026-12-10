/** Query hooks: the only place components read server state from. */
import {
  keepPreviousData,
  useInfiniteQuery,
  useQuery,
  useQueryClient,
} from '@tanstack/react-query';
import { isApiError } from '../api/errors';
import { incidentsApi, notificationsApi, unitsApi } from '../api/endpoints';
import { queryKeys } from '../api/queryKeys';
import type { Incident } from '../api/types';
import type { IncidentFilters } from '../domain/filters';
import type { IncidentPages } from '../realtime/cacheUpdates';

export function useIncidentList(filters: IncidentFilters) {
  return useInfiniteQuery({
    queryKey: queryKeys.incidents.list(filters),
    queryFn: ({ pageParam, signal }) => incidentsApi.list(filters, pageParam, signal),
    initialPageParam: null as string | null,
    getNextPageParam: (lastPage) => lastPage.nextCursor,
    // Keep showing the previous result while a new filter loads (no flashing).
    placeholderData: keepPreviousData,
  });
}

/** Finds an incident in any cached list, to show the drawer instantly. */
function findInLists(
  queryClient: ReturnType<typeof useQueryClient>,
  id: number,
): Incident | undefined {
  for (const [, data] of queryClient.getQueriesData<IncidentPages>({
    queryKey: queryKeys.incidents.lists,
  })) {
    for (const page of data?.pages ?? []) {
      const hit = page.items.find((i) => i.id === id);
      if (hit) return hit;
    }
  }
  return undefined;
}

export function useIncident(id: number) {
  const queryClient = useQueryClient();
  return useQuery<Incident>({
    queryKey: queryKeys.incidents.detail(id),
    queryFn: ({ signal }) => incidentsApi.get(id, signal),
    placeholderData: () => findInLists(queryClient, id),
    retry: (count, error) => count < 2 && !(isApiError(error) && error.status === 404),
  });
}

export function useIncidentAudit(id: number) {
  return useQuery({
    queryKey: queryKeys.incidents.audit(id),
    queryFn: ({ signal }) => incidentsApi.audit(id, signal),
  });
}

export function useUnits() {
  return useQuery({
    queryKey: queryKeys.units,
    queryFn: ({ signal }) => unitsApi.list(signal),
  });
}

export function useNotifications() {
  return useQuery({
    queryKey: queryKeys.notifications,
    queryFn: ({ signal }) => notificationsApi.list(signal),
  });
}
