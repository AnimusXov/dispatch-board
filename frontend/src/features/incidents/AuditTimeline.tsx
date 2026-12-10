import { auditActionLabel, formatTime, formatDateTime } from '../../domain/format';
import { useIncidentAudit } from '../queries';

export function AuditTimeline({ incidentId }: { incidentId: number }) {
  const { data, isPending, isError, refetch } = useIncidentAudit(incidentId);
  if (isPending) return <p className="muted">Loading history…</p>;
  if (isError) {
    return (
      <p role="alert">
        Could not load history.{' '}
        <button type="button" className="link-btn" onClick={() => void refetch()}>
          Retry
        </button>
      </p>
    );
  }
  if (data.length === 0) return <p className="muted">No history yet.</p>;
  return (
    <ol className="timeline" aria-label="Incident history, oldest first">
      {data.map((entry) => (
        <li key={entry.id} className="timeline__item">
          <time className="mono muted" dateTime={entry.at} title={formatDateTime(entry.at)}>
            {formatTime(entry.at)}
          </time>
          <div>
            <strong>{auditActionLabel(entry.action)}</strong>
            {entry.details && <span className="timeline__details"> {entry.details}</span>}
            <div className="muted">by {entry.actor}</div>
          </div>
        </li>
      ))}
    </ol>
  );
}
