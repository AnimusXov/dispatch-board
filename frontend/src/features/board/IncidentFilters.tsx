import { useId } from 'react';
import {
  INCIDENT_STATUSES,
  INCIDENT_TYPES,
  PRIORITIES,
  type IncidentStatus,
  type IncidentType,
  type Priority,
} from '../../api/types';
import { DEFAULT_FILTERS, type IncidentFilters as Filters } from '../../domain/filters';
import { incidentStatusLabel, incidentTypeLabel } from '../../domain/format';

interface Props {
  value: Filters;
  onChange: (next: Filters) => void;
}

export function IncidentFilters({ value, onChange }: Props) {
  const searchId = useId();
  const priorityId = useId();
  const typeId = useId();

  const toggleStatus = (status: IncidentStatus) => {
    const statuses = value.statuses.includes(status)
      ? value.statuses.filter((s) => s !== status)
      : [...value.statuses, status];
    onChange({ ...value, statuses });
  };

  const isDefault =
    value.q === '' &&
    value.priorities.length === 0 &&
    value.types.length === 0 &&
    [...value.statuses].sort().join() === [...DEFAULT_FILTERS.statuses].sort().join();

  return (
    <div className="filters" role="search" aria-label="Filter incidents">
      <fieldset className="filters__statuses">
        <legend className="visually-hidden">Status</legend>
        {INCIDENT_STATUSES.map((status) => (
          <label key={status} className="toggle">
            <input
              type="checkbox"
              checked={value.statuses.includes(status)}
              onChange={() => toggleStatus(status)}
            />
            <span>{incidentStatusLabel(status)}</span>
          </label>
        ))}
      </fieldset>

      <div className="field field--inline">
        <label htmlFor={priorityId}>Priority</label>
        <select
          id={priorityId}
          value={value.priorities[0] ?? ''}
          onChange={(e) =>
            onChange({ ...value, priorities: e.target.value ? [e.target.value as Priority] : [] })
          }
        >
          <option value="">All</option>
          {PRIORITIES.map((p) => (
            <option key={p} value={p}>
              {p}
            </option>
          ))}
        </select>
      </div>

      <div className="field field--inline">
        <label htmlFor={typeId}>Type</label>
        <select
          id={typeId}
          value={value.types[0] ?? ''}
          onChange={(e) =>
            onChange({ ...value, types: e.target.value ? [e.target.value as IncidentType] : [] })
          }
        >
          <option value="">All</option>
          {INCIDENT_TYPES.map((t) => (
            <option key={t} value={t}>
              {incidentTypeLabel(t)}
            </option>
          ))}
        </select>
      </div>

      <div className="field field--inline filters__search">
        <label htmlFor={searchId} className="visually-hidden">
          Search address or description
        </label>
        <input
          id={searchId}
          type="search"
          placeholder="Search address or description…"
          value={value.q}
          maxLength={100}
          onChange={(e) => onChange({ ...value, q: e.target.value })}
        />
      </div>

      {!isDefault && (
        <button
          type="button"
          className="btn btn--ghost btn--small"
          onClick={() => onChange(DEFAULT_FILTERS)}
        >
          Reset
        </button>
      )}
    </div>
  );
}
