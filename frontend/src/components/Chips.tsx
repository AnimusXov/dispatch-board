import type { IncidentStatus, Priority, UnitStatus } from '../api/types';
import { incidentStatusLabel, unitStatusLabel } from '../domain/format';

const PRIORITY_TITLE: Record<Priority, string> = {
  P1: 'Priority 1 (most urgent)',
  P2: 'Priority 2',
  P3: 'Priority 3',
  P4: 'Priority 4',
};

export function PriorityBadge({ priority }: { priority: Priority }) {
  return (
    <span
      className={`priority priority--${priority.toLowerCase()}`}
      title={PRIORITY_TITLE[priority]}
    >
      {priority}
    </span>
  );
}

export function IncidentStatusChip({ status }: { status: IncidentStatus }) {
  return (
    <span className={`chip chip--incident-${status.toLowerCase().replace('_', '-')}`}>
      {incidentStatusLabel(status)}
    </span>
  );
}

export function UnitStatusChip({ status }: { status: UnitStatus }) {
  return (
    <span className={`chip chip--unit-${status.toLowerCase().replace(/_/g, '-')}`}>
      {unitStatusLabel(status)}
    </span>
  );
}
