import { useMutation, useQueryClient } from '@tanstack/react-query';
import { useEffect, useId, useRef, useState, type KeyboardEvent } from 'react';
import { incidentsApi } from '../../api/endpoints';
import { describeError } from '../../api/errorMessages';
import { isApiError } from '../../api/errors';
import { queryKeys } from '../../api/queryKeys';
import {
  PRIORITIES,
  type Incident,
  type IncidentStatus,
  type Priority,
  type UpdateIncidentRequest,
} from '../../api/types';
import { useCurrentUser } from '../../auth/useAuth';
import { IncidentStatusChip, PriorityBadge, UnitStatusChip } from '../../components/Chips';
import { formatDateTime, incidentTypeLabel } from '../../domain/format';
import { allowedTransitions, canManageIncidents } from '../../domain/transitions';
import { applyIncident } from '../../realtime/cacheUpdates';
import { useIncident, useUnits } from '../queries';
import { AuditTimeline } from './AuditTimeline';
import { DESCRIPTION_MAX } from './validation';

const TRANSITION_LABEL: Record<IncidentStatus, string> = {
  NEW: 'Reopen',
  DISPATCHED: 'Mark dispatched',
  ON_SCENE: 'Mark on scene',
  CLOSED: 'Close incident',
};

interface Notice {
  tone: 'warning' | 'error';
  text: string;
}

interface Props {
  incidentId: number;
  onClose: () => void;
}

export function IncidentDrawer({ incidentId, onClose }: Props) {
  const user = useCurrentUser();
  const canEdit = canManageIncidents(user);
  const queryClient = useQueryClient();
  const { data: incident, isPending, error } = useIncident(incidentId);
  const { data: units } = useUnits();
  const [notice, setNotice] = useState<Notice | null>(null);
  const [draft, setDraft] = useState<string | null>(null);
  const [unitToAssign, setUnitToAssign] = useState('');
  const headingRef = useRef<HTMLHeadingElement>(null);
  const ids = { priority: useId(), description: useId(), assign: useId() };

  useEffect(() => {
    const previous = document.activeElement as HTMLElement | null;
    headingRef.current?.focus();
    return () => {
      if (previous?.isConnected) previous.focus();
    };
  }, []);

  /** Reloads the incident from the server and pushes it into every cache. */
  const reload = async () => {
    try {
      applyIncident(queryClient, await incidentsApi.get(incidentId));
    } catch {
      void queryClient.invalidateQueries({ queryKey: queryKeys.incidents.detail(incidentId) });
    }
  };

  const onMutationError = (err: unknown) => {
    const stale = isApiError(err) && err.code === 'STALE_VERSION';
    setNotice({ tone: stale ? 'warning' : 'error', text: describeError(err) });
    if (isApiError(err)) {
      if (err.code === 'STALE_VERSION' || err.code === 'INVALID_TRANSITION') void reload();
      if (err.code === 'UNIT_BUSY')
        void queryClient.invalidateQueries({ queryKey: queryKeys.units });
    }
  };

  const onIncidentSaved = (updated: Incident) => {
    applyIncident(queryClient, updated);
    setNotice(null);
  };

  const update = useMutation({
    mutationFn: (changes: Omit<UpdateIncidentRequest, 'version'>) => {
      // Always send the newest version we know about (live updates may have bumped it).
      const latest = queryClient.getQueryData<Incident>(queryKeys.incidents.detail(incidentId));
      const version = latest?.version ?? incident?.version ?? 0;
      return incidentsApi.update(incidentId, { ...changes, version });
    },
    onSuccess: (updated, changes) => {
      onIncidentSaved(updated);
      if (changes.description !== undefined) setDraft(null);
      if (changes.status === 'CLOSED') {
        void queryClient.invalidateQueries({ queryKey: queryKeys.units });
      }
    },
    onError: onMutationError,
  });

  const assign = useMutation({
    mutationFn: (unitId: number) => incidentsApi.assign(incidentId, unitId),
    onSuccess: (updated) => {
      onIncidentSaved(updated);
      setUnitToAssign('');
      void queryClient.invalidateQueries({ queryKey: queryKeys.units });
    },
    onError: onMutationError,
  });

  const unassign = useMutation({
    mutationFn: (unitId: number) => incidentsApi.unassign(incidentId, unitId),
    onSuccess: (updated) => {
      onIncidentSaved(updated);
      void queryClient.invalidateQueries({ queryKey: queryKeys.units });
    },
    onError: onMutationError,
  });

  const busy = update.isPending || assign.isPending || unassign.isPending;

  const onKeyDown = (e: KeyboardEvent) => {
    if (e.key === 'Escape' && !e.defaultPrevented) onClose();
  };

  const availableUnits = units?.filter((u) => u.status === 'AVAILABLE') ?? [];
  const closed = incident?.status === 'CLOSED';

  return (
    <aside className="drawer" aria-labelledby="drawer-title" onKeyDown={onKeyDown}>
      <header className="drawer__header">
        <h2 id="drawer-title" ref={headingRef} tabIndex={-1} className="mono">
          {incident?.number ?? 'Incident'}
        </h2>
        <button
          type="button"
          className="icon-btn"
          aria-label="Close incident details"
          onClick={onClose}
        >
          ×
        </button>
      </header>

      {isPending && !incident && <p className="drawer__section muted">Loading incident…</p>}
      {error && !incident && (
        <p className="drawer__section" role="alert">
          {describeError(error)}
        </p>
      )}

      {incident && (
        <div className="drawer__body">
          {notice && (
            <div className={`alert alert--${notice.tone}`} role="alert">
              <span>{notice.text}</span>
              <button
                type="button"
                className="icon-btn"
                aria-label="Dismiss message"
                onClick={() => setNotice(null)}
              >
                ×
              </button>
            </div>
          )}

          <section className="drawer__section">
            <div className="drawer__badges">
              <PriorityBadge priority={incident.priority} />
              <IncidentStatusChip status={incident.status} />
              <span className="type-tag">{incidentTypeLabel(incident.type)}</span>
            </div>
            <p className="drawer__address">{incident.address}</p>
            <dl className="facts">
              <dt>Created</dt>
              <dd>
                {formatDateTime(incident.createdAt)} by {incident.createdBy}
              </dd>
              <dt>Updated</dt>
              <dd>{formatDateTime(incident.updatedAt)}</dd>
              <dt>Version</dt>
              <dd className="mono">{incident.version}</dd>
            </dl>
          </section>

          {canEdit && !closed && (
            <section className="drawer__section" aria-labelledby="status-actions">
              <h3 id="status-actions">Status</h3>
              <div className="button-row">
                {allowedTransitions(incident.status).map((to) => (
                  <button
                    key={to}
                    type="button"
                    className={`btn ${to === 'CLOSED' ? 'btn--danger' : 'btn--primary'}`}
                    disabled={busy}
                    onClick={() => update.mutate({ status: to })}
                  >
                    {TRANSITION_LABEL[to]}
                  </button>
                ))}
              </div>
            </section>
          )}

          <section className="drawer__section">
            <div className="field field--inline">
              <label htmlFor={ids.priority}>Priority</label>
              <select
                id={ids.priority}
                value={incident.priority}
                disabled={!canEdit || closed || busy}
                onChange={(e) => update.mutate({ priority: e.target.value as Priority })}
              >
                {PRIORITIES.map((p) => (
                  <option key={p} value={p}>
                    {p}
                  </option>
                ))}
              </select>
            </div>
          </section>

          <section className="drawer__section">
            <div className="section-title">
              <h3 id={ids.description}>Description</h3>
              {canEdit && draft === null && (
                <button
                  type="button"
                  className="btn btn--small"
                  onClick={() => setDraft(incident.description)}
                >
                  Edit
                </button>
              )}
            </div>
            {draft === null ? (
              <p className="drawer__description">
                {incident.description || <span className="muted">No description.</span>}
              </p>
            ) : (
              <>
                <textarea
                  aria-labelledby={ids.description}
                  rows={5}
                  value={draft}
                  maxLength={DESCRIPTION_MAX}
                  onChange={(e) => setDraft(e.target.value)}
                />
                <div className="button-row">
                  <span className="muted">
                    {draft.length}/{DESCRIPTION_MAX}
                  </span>
                  <button
                    type="button"
                    className="btn"
                    onClick={() => setDraft(null)}
                    disabled={busy}
                  >
                    Cancel
                  </button>
                  <button
                    type="button"
                    className="btn btn--primary"
                    disabled={busy || draft === incident.description}
                    onClick={() => update.mutate({ description: draft })}
                  >
                    Save description
                  </button>
                </div>
              </>
            )}
          </section>

          <section className="drawer__section" aria-labelledby="assigned-heading">
            <h3 id="assigned-heading">Assigned units</h3>
            {incident.assignedUnits.length === 0 ? (
              <p className="muted">No units assigned.</p>
            ) : (
              <ul className="assigned">
                {incident.assignedUnits.map((u) => (
                  <li key={u.unitId}>
                    <span className="mono">{u.callSign}</span>
                    <UnitStatusChip status={u.status} />
                    {canEdit && (
                      <button
                        type="button"
                        className="btn btn--small"
                        disabled={busy}
                        aria-label={`Unassign ${u.callSign}`}
                        onClick={() => unassign.mutate(u.unitId)}
                      >
                        Unassign
                      </button>
                    )}
                  </li>
                ))}
              </ul>
            )}
            {canEdit && !closed && (
              <form
                className="assign-form"
                onSubmit={(e) => {
                  e.preventDefault();
                  if (unitToAssign) assign.mutate(Number(unitToAssign));
                }}
              >
                <label htmlFor={ids.assign}>Assign unit</label>
                <select
                  id={ids.assign}
                  value={unitToAssign}
                  onChange={(e) => setUnitToAssign(e.target.value)}
                  disabled={busy}
                >
                  <option value="">
                    {availableUnits.length === 0 ? 'No units available' : 'Select available unit…'}
                  </option>
                  {availableUnits.map((u) => (
                    <option key={u.id} value={u.id}>
                      {u.callSign}
                    </option>
                  ))}
                </select>
                <button type="submit" className="btn btn--primary" disabled={!unitToAssign || busy}>
                  Assign
                </button>
              </form>
            )}
          </section>

          <section className="drawer__section" aria-labelledby="history-heading">
            <h3 id="history-heading">History</h3>
            <AuditTimeline incidentId={incident.id} />
          </section>
        </div>
      )}
    </aside>
  );
}
