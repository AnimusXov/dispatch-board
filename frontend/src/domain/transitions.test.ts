import { describe, expect, it } from 'vitest';
import {
  allowedTransitions,
  canChangeUnitStatus,
  canManageIncidents,
  canTransition,
  canViewAuditLog,
} from './transitions';

describe('allowedTransitions', () => {
  it('matches the contract', () => {
    expect(allowedTransitions('NEW')).toEqual(['DISPATCHED', 'CLOSED']);
    expect(allowedTransitions('DISPATCHED')).toEqual(['ON_SCENE', 'CLOSED']);
    expect(allowedTransitions('ON_SCENE')).toEqual(['CLOSED']);
    expect(allowedTransitions('CLOSED')).toEqual([]);
  });

  it.each([
    ['NEW', 'ON_SCENE'],
    ['ON_SCENE', 'DISPATCHED'],
    ['CLOSED', 'NEW'],
    ['DISPATCHED', 'NEW'],
  ] as const)('rejects %s -> %s', (from, to) => {
    expect(canTransition(from, to)).toBe(false);
  });

  it('accepts NEW -> CLOSED and DISPATCHED -> CLOSED', () => {
    expect(canTransition('NEW', 'CLOSED')).toBe(true);
    expect(canTransition('DISPATCHED', 'CLOSED')).toBe(true);
  });
});

describe('role helpers', () => {
  const dispatcher = { role: 'DISPATCHER' as const, unitId: null };
  const admin = { role: 'ADMIN' as const, unitId: null };
  const officer = { role: 'OFFICER' as const, unitId: 2 };

  it('lets dispatchers and admins manage incidents, not officers', () => {
    expect(canManageIncidents(dispatcher)).toBe(true);
    expect(canManageIncidents(admin)).toBe(true);
    expect(canManageIncidents(officer)).toBe(false);
    expect(canManageIncidents(null)).toBe(false);
  });

  it('limits officers to their own unit', () => {
    expect(canChangeUnitStatus(officer, { id: 2 })).toBe(true);
    expect(canChangeUnitStatus(officer, { id: 3 })).toBe(false);
    expect(canChangeUnitStatus({ role: 'OFFICER', unitId: null }, { id: 3 })).toBe(false);
    expect(canChangeUnitStatus(dispatcher, { id: 3 })).toBe(true);
  });

  it('shows the audit log to admins only', () => {
    expect(canViewAuditLog(admin)).toBe(true);
    expect(canViewAuditLog(dispatcher)).toBe(false);
  });
});
