import { keepPreviousData, useQuery } from '@tanstack/react-query';
import { useState } from 'react';
import { Navigate } from 'react-router';
import { auditApi, AUDIT_PAGE_SIZE } from '../../api/endpoints';
import { describeError } from '../../api/errorMessages';
import { isApiError } from '../../api/errors';
import { queryKeys } from '../../api/queryKeys';
import { useCurrentUser } from '../../auth/useAuth';
import { auditActionLabel, formatDateTime } from '../../domain/format';
import { canViewAuditLog } from '../../domain/transitions';

/**
 * Agency-wide audit log (ADMIN). Keyset pagination only moves forward, so we
 * keep the stack of cursors we have visited to offer "Newer" as well.
 */
export function AuditLogPage() {
  const user = useCurrentUser();
  const [cursors, setCursors] = useState<(string | null)[]>([null]);
  const cursor = cursors[cursors.length - 1] ?? null;
  const page = cursors.length;

  const query = useQuery({
    queryKey: [...queryKeys.auditLog, cursor],
    queryFn: ({ signal }) => auditApi.list(cursor, AUDIT_PAGE_SIZE, signal),
    placeholderData: keepPreviousData,
    enabled: canViewAuditLog(user),
  });

  if (!canViewAuditLog(user)) return <Navigate to="/" replace />;

  const forbidden = isApiError(query.error) && query.error.status === 403;

  return (
    <section className="panel audit-page" aria-labelledby="audit-heading">
      <header className="panel__header">
        <h1 id="audit-heading">Audit log</h1>
        <span className="muted">{user.agencyName} · append-only</span>
      </header>
      {query.isPending && <p className="panel__empty muted">Loading audit log…</p>}
      {query.isError && (
        <p className="panel__empty" role="alert">
          {forbidden ? 'Only administrators can view the audit log.' : describeError(query.error)}
        </p>
      )}
      {query.data && (
        <>
          <table className="grid">
            <caption className="visually-hidden">Audit entries, newest first</caption>
            <thead>
              <tr>
                <th scope="col">Time</th>
                <th scope="col">Actor</th>
                <th scope="col">Action</th>
                <th scope="col">Entity</th>
                <th scope="col">Details</th>
              </tr>
            </thead>
            <tbody>
              {query.data.items.map((entry) => (
                <tr key={entry.id}>
                  <td className="mono">{formatDateTime(entry.at)}</td>
                  <td>{entry.actor}</td>
                  <td>{auditActionLabel(entry.action)}</td>
                  <td className="mono">
                    {entry.entityType} #{entry.entityId}
                  </td>
                  <td>{entry.details}</td>
                </tr>
              ))}
            </tbody>
          </table>
          <nav className="pager" aria-label="Audit log pages">
            <button
              type="button"
              className="btn"
              disabled={page === 1 || query.isFetching}
              onClick={() => setCursors((c) => c.slice(0, -1))}
            >
              ← Newer
            </button>
            <span className="muted">Page {page}</span>
            <button
              type="button"
              className="btn"
              disabled={!query.data.nextCursor || query.isFetching || query.isPlaceholderData}
              onClick={() => {
                const next = query.data?.nextCursor;
                if (next) setCursors((c) => [...c, next]);
              }}
            >
              Older →
            </button>
          </nav>
        </>
      )}
    </section>
  );
}
