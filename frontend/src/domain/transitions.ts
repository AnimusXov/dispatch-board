import type { IncidentStatus, Role, Unit, User } from '../api/types';

/** Allowed incident status moves, exactly as in the API contract. */
const TRANSITIONS: Record<IncidentStatus, readonly IncidentStatus[]> = {
  NEW: ['DISPATCHED', 'CLOSED'],
  DISPATCHED: ['ON_SCENE', 'CLOSED'],
  ON_SCENE: ['CLOSED'],
  CLOSED: [],
};

export function allowedTransitions(from: IncidentStatus): readonly IncidentStatus[] {
  return TRANSITIONS[from];
}

export function canTransition(from: IncidentStatus, to: IncidentStatus): boolean {
  return TRANSITIONS[from].includes(to);
}

export const OPEN_STATUSES: readonly IncidentStatus[] = ['NEW', 'DISPATCHED', 'ON_SCENE'];

/* Role checks. The server is the authority; these only shape the UI. */

const MANAGES_INCIDENTS: readonly Role[] = ['DISPATCHER', 'ADMIN'];

export function canManageIncidents(user: Pick<User, 'role'> | null | undefined): boolean {
  return !!user && MANAGES_INCIDENTS.includes(user.role);
}

export function canChangeUnitStatus(
  user: Pick<User, 'role' | 'unitId'> | null | undefined,
  unit: Pick<Unit, 'id'>,
): boolean {
  if (!user) return false;
  if (MANAGES_INCIDENTS.includes(user.role)) return true;
  return user.role === 'OFFICER' && user.unitId != null && user.unitId === unit.id;
}

export function canViewAuditLog(user: Pick<User, 'role'> | null | undefined): boolean {
  return user?.role === 'ADMIN';
}
