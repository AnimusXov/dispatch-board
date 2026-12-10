import type { Incident } from '../../api/types';
import { IncidentStatusChip, PriorityBadge } from '../../components/Chips';
import { formatAge, formatDateTime, incidentTypeLabel } from '../../domain/format';
import { useNow } from '../../hooks/useNow';
import { useHighlightedIncidents } from '../../realtime/highlights';

interface Props {
  incidents: Incident[];
  selectedId: number | null;
  onSelect: (id: number) => void;
}

export function IncidentTable({ incidents, selectedId, onSelect }: Props) {
  const now = useNow();
  const highlighted = useHighlightedIncidents();

  return (
    <table className="grid incidents">
      <caption className="visually-hidden">Incident queue, newest first</caption>
      <thead>
        <tr>
          <th scope="col">Incident</th>
          <th scope="col">Pri</th>
          <th scope="col">Type</th>
          <th scope="col">Address</th>
          <th scope="col">Status</th>
          <th scope="col">Units</th>
          <th scope="col" className="num">
            Age
          </th>
        </tr>
      </thead>
      <tbody>
        {incidents.map((incident) => {
          const selected = incident.id === selectedId;
          const classes = [
            'incidents__row',
            `incidents__row--${incident.priority.toLowerCase()}`,
            selected && 'is-selected',
            highlighted.has(incident.id) && 'is-new',
          ]
            .filter(Boolean)
            .join(' ');
          return (
            <tr
              key={incident.id}
              className={classes}
              aria-selected={selected}
              data-testid={`incident-row-${incident.id}`}
              onClick={() => onSelect(incident.id)}
            >
              <td>
                <button
                  type="button"
                  className="link-btn mono"
                  aria-label={`Open incident ${incident.number}`}
                  onClick={(e) => {
                    e.stopPropagation();
                    onSelect(incident.id);
                  }}
                >
                  {incident.number}
                </button>
                {highlighted.has(incident.id) && <span className="new-tag">NEW</span>}
              </td>
              <td>
                <PriorityBadge priority={incident.priority} />
              </td>
              <td>{incidentTypeLabel(incident.type)}</td>
              <td className="incidents__address" title={incident.description || undefined}>
                {incident.address}
              </td>
              <td>
                <IncidentStatusChip status={incident.status} />
              </td>
              <td className="mono">
                {incident.assignedUnits.length === 0 ? (
                  <span className="muted">—</span>
                ) : (
                  incident.assignedUnits.map((u) => u.callSign).join(', ')
                )}
              </td>
              <td className="num mono" title={formatDateTime(incident.createdAt)}>
                {formatAge(incident.createdAt, now)}
              </td>
            </tr>
          );
        })}
      </tbody>
    </table>
  );
}
