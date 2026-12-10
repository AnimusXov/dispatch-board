import { useMutation } from '@tanstack/react-query';
import { unitsApi } from '../../api/endpoints';
import { describeError } from '../../api/errorMessages';
import { queryKeys } from '../../api/queryKeys';
import { UNIT_STATUSES, type Unit, type UnitStatus } from '../../api/types';
import { useCurrentUser } from '../../auth/useAuth';
import { UnitStatusChip } from '../../components/Chips';
import { MenuButton } from '../../components/MenuButton';
import { showToast } from '../../components/toastStore';
import { unitStatusLabel } from '../../domain/format';
import { canChangeUnitStatus } from '../../domain/transitions';
import { applyUnit } from '../../realtime/cacheUpdates';
import { useUnits } from '../queries';
import { useQueryClient } from '@tanstack/react-query';

interface Props {
  onOpenIncident: (id: number) => void;
}

export function UnitsPanel({ onOpenIncident }: Props) {
  const user = useCurrentUser();
  const queryClient = useQueryClient();
  const { data: units, isPending, isError, refetch } = useUnits();

  const setStatus = useMutation({
    mutationFn: ({ unit, status }: { unit: Unit; status: UnitStatus }) =>
      unitsApi.setStatus(unit.id, status),
    onSuccess: (unit) => {
      applyUnit(queryClient, unit);
      // ON_SCENE may also move the incident; the live INCIDENT_UPDATED covers
      // it, this is the fallback when the socket is down.
      if (unit.incidentId != null) {
        void queryClient.invalidateQueries({
          queryKey: queryKeys.incidents.detail(unit.incidentId),
        });
      }
    },
    onError: (error, { unit }) => {
      showToast({
        tone: 'error',
        title: `Could not change ${unit.callSign}`,
        body: describeError(error),
      });
      void queryClient.invalidateQueries({ queryKey: queryKeys.units });
    },
  });

  const available = units?.filter((u) => u.status === 'AVAILABLE').length ?? 0;

  return (
    <section className="panel units" aria-labelledby="units-heading">
      <header className="panel__header">
        <h2 id="units-heading">Units</h2>
        {units && (
          <span className="muted">
            {available}/{units.length} available
          </span>
        )}
      </header>
      {isPending && <p className="panel__empty muted">Loading units…</p>}
      {isError && (
        <div className="panel__empty" role="alert">
          Could not load units.{' '}
          <button type="button" className="link-btn" onClick={() => void refetch()}>
            Retry
          </button>
        </div>
      )}
      {units && (
        <div className="units__scroll">
          <table className="grid units__table">
            <caption className="visually-hidden">Units and their status</caption>
            <thead>
              <tr>
                <th scope="col">Unit</th>
                <th scope="col">Status</th>
                <th scope="col">Incident</th>
                <th scope="col">
                  <span className="visually-hidden">Actions</span>
                </th>
              </tr>
            </thead>
            <tbody>
              {units.map((unit) => {
                const own = user.unitId === unit.id;
                const allowed = canChangeUnitStatus(user, unit);
                const pending = setStatus.isPending && setStatus.variables?.unit.id === unit.id;
                return (
                  <tr
                    key={unit.id}
                    data-testid={`unit-row-${unit.callSign}`}
                    className={own ? 'is-own' : undefined}
                  >
                    <th scope="row" className="mono">
                      {unit.callSign}
                      {own && <span className="own-tag">you</span>}
                    </th>
                    <td>
                      <UnitStatusChip status={unit.status} />
                    </td>
                    <td>
                      {unit.incidentId != null && unit.incidentNumber ? (
                        <button
                          type="button"
                          className="link-btn mono"
                          onClick={() => onOpenIncident(unit.incidentId!)}
                        >
                          {unit.incidentNumber}
                        </button>
                      ) : (
                        <span className="muted">—</span>
                      )}
                    </td>
                    <td className="num">
                      {allowed && (
                        <MenuButton
                          label={`Change status of ${unit.callSign}`}
                          disabled={pending}
                          items={UNIT_STATUSES.map((s) => ({
                            value: s,
                            label: unitStatusLabel(s),
                            disabled: s === unit.status,
                          }))}
                          onSelect={(status) => setStatus.mutate({ unit, status })}
                        >
                          {pending ? 'Saving…' : 'Status ▾'}
                        </MenuButton>
                      )}
                    </td>
                  </tr>
                );
              })}
            </tbody>
          </table>
        </div>
      )}
    </section>
  );
}
