import { useCallback, useEffect, useMemo, useRef, useState } from 'react';
import { useSearchParams } from 'react-router';
import { describeError } from '../../api/errorMessages';
import type { Incident } from '../../api/types';
import { useCurrentUser } from '../../auth/useAuth';
import {
  DEFAULT_FILTERS,
  normalizeFilters,
  type IncidentFilters as Filters,
} from '../../domain/filters';
import { canManageIncidents } from '../../domain/transitions';
import { useDebouncedValue } from '../../hooks/useDebouncedValue';
import { IncidentDrawer } from '../incidents/IncidentDrawer';
import { NewIncidentDialog } from '../incidents/NewIncidentDialog';
import { useIncidentList } from '../queries';
import { IncidentFilters } from './IncidentFilters';
import { IncidentTable } from './IncidentTable';
import { UnitsPanel } from './UnitsPanel';

export function BoardPage() {
  const user = useCurrentUser();
  const [filters, setFilters] = useState<Filters>(DEFAULT_FILTERS);
  const debouncedQ = useDebouncedValue(filters.q, 300);
  const queryFilters = useMemo(
    () => normalizeFilters({ ...filters, q: debouncedQ }),
    [filters, debouncedQ],
  );
  const list = useIncidentList(queryFilters);
  const { hasNextPage, isFetchingNextPage, fetchNextPage } = list;

  const [params, setParams] = useSearchParams();
  const selectedId = Number(params.get('incident')) || null;
  const [creating, setCreating] = useState(false);

  const select = useCallback(
    (id: number | null) =>
      setParams(
        (prev) => {
          const next = new URLSearchParams(prev);
          if (id === null) next.delete('incident');
          else next.set('incident', String(id));
          return next;
        },
        { replace: true },
      ),
    [setParams],
  );

  const incidents = useMemo(() => {
    const seen = new Set<number>();
    const out: Incident[] = [];
    for (const page of list.data?.pages ?? []) {
      for (const incident of page.items) {
        if (!seen.has(incident.id)) {
          seen.add(incident.id);
          out.push(incident);
        }
      }
    }
    return out;
  }, [list.data]);

  // Infinite scroll: load the next keyset page when the sentinel scrolls into view.
  const sentinelRef = useRef<HTMLDivElement>(null);
  useEffect(() => {
    const node = sentinelRef.current;
    if (!node || !hasNextPage || typeof IntersectionObserver === 'undefined') return;
    const observer = new IntersectionObserver(
      (entries) => {
        if (entries.some((e) => e.isIntersecting) && !isFetchingNextPage) void fetchNextPage();
      },
      { rootMargin: '200px' },
    );
    observer.observe(node);
    return () => observer.disconnect();
  }, [hasNextPage, isFetchingNextPage, fetchNextPage]);

  return (
    <div className={`board ${selectedId ? 'board--with-drawer' : ''}`}>
      <section className="panel queue" aria-labelledby="queue-heading">
        <header className="panel__header">
          <h1 id="queue-heading">Incident queue</h1>
          <span className="muted" aria-live="polite">
            {list.isSuccess && `${incidents.length}${hasNextPage ? '+' : ''} shown`}
            {list.isFetching && !list.isFetchingNextPage && list.isSuccess && ' · updating…'}
          </span>
          {canManageIncidents(user) && (
            <button
              type="button"
              className="btn btn--primary queue__new"
              onClick={() => setCreating(true)}
            >
              + New incident
            </button>
          )}
        </header>
        <IncidentFilters value={filters} onChange={setFilters} />
        <div className="queue__scroll">
          {list.isPending && <p className="panel__empty muted">Loading incidents…</p>}
          {list.isError && (
            <div className="panel__empty" role="alert">
              {describeError(list.error)}{' '}
              <button type="button" className="link-btn" onClick={() => void list.refetch()}>
                Retry
              </button>
            </div>
          )}
          {list.isSuccess && incidents.length === 0 && (
            <p className="panel__empty muted">No incidents match these filters.</p>
          )}
          {incidents.length > 0 && (
            <IncidentTable incidents={incidents} selectedId={selectedId} onSelect={select} />
          )}
          <div ref={sentinelRef} className="queue__footer">
            {hasNextPage && (
              <button
                type="button"
                className="btn"
                onClick={() => void fetchNextPage()}
                disabled={isFetchingNextPage}
              >
                {isFetchingNextPage ? 'Loading…' : 'Load more'}
              </button>
            )}
            {list.isFetchNextPageError && (
              <span role="alert" className="field__error">
                Could not load more incidents.
              </span>
            )}
          </div>
        </div>
      </section>

      <UnitsPanel onOpenIncident={select} />

      {selectedId && (
        <IncidentDrawer key={selectedId} incidentId={selectedId} onClose={() => select(null)} />
      )}

      {creating && (
        <NewIncidentDialog
          onClose={() => setCreating(false)}
          onCreated={(incident) => {
            setCreating(false);
            select(incident.id);
          }}
        />
      )}
    </div>
  );
}
