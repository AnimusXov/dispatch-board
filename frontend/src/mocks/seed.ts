/**
 * Deterministic demo data mirroring the seeded back end described in
 * docs/api-contract.md: two agencies, four demo users, eight units per agency
 * and a realistic mix of open and closed incidents.
 */
import type { IncidentStatus, IncidentType, Priority, Role, UnitStatus } from '../api/types';

export interface MockUser {
  id: number;
  username: string;
  password: string;
  displayName: string;
  role: Role;
  agencyId: number;
  unitId: number | null;
}

export interface MockUnit {
  id: number;
  agencyId: number;
  callSign: string;
  status: UnitStatus;
  incidentId: number | null;
  updatedAt: string;
}

export interface MockIncident {
  id: number;
  agencyId: number;
  type: IncidentType;
  priority: Priority;
  status: IncidentStatus;
  address: string;
  description: string;
  createdAt: string;
  updatedAt: string;
  createdBy: string;
  version: number;
  unitIds: number[];
}

export interface MockAudit {
  id: number;
  agencyId: number;
  at: string;
  actor: string;
  action: string;
  entityType: 'INCIDENT' | 'UNIT';
  entityId: number;
  details: string;
}

export interface MockNotification {
  id: number;
  agencyId: number;
  /** null = agency-wide; otherwise only for this user. */
  userId: number | null;
  priority: Priority;
  message: string;
  incidentId: number | null;
  createdAt: string;
  read: boolean;
}

export interface MockState {
  agencies: { id: number; name: string }[];
  users: MockUser[];
  units: MockUnit[];
  incidents: MockIncident[];
  audit: MockAudit[];
  notifications: MockNotification[];
  seq: { incident: number; audit: number; notification: number };
}

export const DEMO_PASSWORD = 'demo123';

/** Small deterministic PRNG so every reset produces the same board. */
function mulberry32(seed: number) {
  let a = seed;
  return () => {
    a |= 0;
    a = (a + 0x6d2b79f5) | 0;
    let t = Math.imul(a ^ (a >>> 15), 1 | a);
    t = (t + Math.imul(t ^ (t >>> 7), 61 | t)) ^ t;
    return ((t ^ (t >>> 14)) >>> 0) / 4294967296;
  };
}

const STREETS = [
  'Oak Street',
  'Mill Road',
  'Harbor Avenue',
  'Pine Lane',
  'Maple Drive',
  'Station Road',
  'Elm Court',
  'River Walk',
  'Church Street',
  'Market Square',
  'Hillside Terrace',
  'Lakeview Boulevard',
  'Cedar Way',
  'Bridge Street',
  'Willow Crescent',
  'Industrial Park Road',
];

const DESCRIPTIONS: Record<IncidentType, string[]> = {
  MEDICAL: [
    'Elderly man collapsed, breathing',
    'Caller reports chest pain, conscious',
    'Cyclist fell, head injury',
  ],
  FIRE: ['Smoke from roof', 'Kitchen fire, occupants outside', 'Bin fire spreading to fence'],
  TRAFFIC: [
    'Two-car collision, blocking lane',
    'Vehicle in ditch, driver out',
    'Traffic lights out at junction',
  ],
  THEFT: ['Shoplifter detained by staff', 'Bicycle stolen from rack', 'Wallet snatched'],
  ASSAULT: ['Fight outside bar, two males', 'Caller assaulted by known person'],
  BURGLARY: ['Break-in reported, rear window', 'Alarm activation, door forced'],
  DISTURBANCE: ['Loud party, repeated complaint', 'Group shouting in car park'],
  OTHER: ['Lost child reunited, follow-up', 'Suspicious package near entrance'],
};

const TYPES = Object.keys(DESCRIPTIONS) as IncidentType[];

function pick<T>(rand: () => number, items: readonly T[]): T {
  return items[Math.floor(rand() * items.length)]!;
}

export function createSeed(now: number = Date.now()): MockState {
  const rand = mulberry32(20261210);
  const iso = (msAgo: number) => new Date(now - msAgo).toISOString();
  const MIN = 60_000;

  const agencies = [
    { id: 1, name: 'North County PD' },
    { id: 2, name: 'South Valley PD' },
  ];

  const units: MockUnit[] = [];
  let unitId = 1;
  for (const [agencyId, prefix, start] of [
    [1, 'N', 11],
    [2, 'S', 21],
  ] as const) {
    for (let k = 0; k < 8; k++) {
      units.push({
        id: unitId++,
        agencyId,
        callSign: `${prefix}-${start + k}`,
        status: k === 7 ? 'OUT_OF_SERVICE' : 'AVAILABLE',
        incidentId: null,
        updatedAt: iso(240 * MIN),
      });
    }
  }
  const n12 = units.find((u) => u.callSign === 'N-12')!;

  const users: MockUser[] = [
    {
      id: 1,
      username: 'dispatcher.north',
      password: DEMO_PASSWORD,
      displayName: 'Anna Kowalska',
      role: 'DISPATCHER',
      agencyId: 1,
      unitId: null,
    },
    {
      id: 2,
      username: 'officer.north',
      password: DEMO_PASSWORD,
      displayName: 'James Carter',
      role: 'OFFICER',
      agencyId: 1,
      unitId: n12.id,
    },
    {
      id: 3,
      username: 'admin.north',
      password: DEMO_PASSWORD,
      displayName: 'Linda Moore',
      role: 'ADMIN',
      agencyId: 1,
      unitId: null,
    },
    {
      id: 4,
      username: 'dispatcher.south',
      password: DEMO_PASSWORD,
      displayName: 'Carlos Rivera',
      role: 'DISPATCHER',
      agencyId: 2,
      unitId: null,
    },
  ];

  const state: MockState = {
    agencies,
    users,
    units,
    incidents: [],
    audit: [],
    notifications: [],
    seq: { incident: 100, audit: 1, notification: 1 },
  };

  const audit = (e: Omit<MockAudit, 'id'>) => state.audit.push({ id: state.seq.audit++, ...e });

  // Plan: [agencyId, status, minutesAgo] — closed history first so ids rise with time.
  const plan: [number, IncidentStatus, number][] = [];
  for (let k = 0; k < 64; k++) plan.push([1, 'CLOSED', 4320 - k * 62 - Math.floor(rand() * 30)]);
  for (let k = 0; k < 10; k++) plan.push([2, 'CLOSED', 4000 - k * 300]);
  const openNorth: IncidentStatus[] = [
    'ON_SCENE',
    'DISPATCHED',
    'ON_SCENE',
    'NEW',
    'DISPATCHED',
    'NEW',
    'DISPATCHED',
    'NEW',
    'NEW',
  ];
  openNorth.forEach((status, k) => plan.push([1, status, 95 - k * 10]));
  plan.push([2, 'DISPATCHED', 40], [2, 'NEW', 12], [2, 'NEW', 5]);
  plan.sort((a, b) => b[2] - a[2]);

  const freeUnit = (agencyId: number) =>
    units.find(
      (u) =>
        u.agencyId === agencyId &&
        u.status === 'AVAILABLE' &&
        u.incidentId === null &&
        u.id !== n12.id, // keep the officer's unit free so the demo can assign it
    );

  for (const [agencyId, status, minutesAgo] of plan) {
    const type = pick(rand, TYPES);
    const priority: Priority =
      type === 'FIRE' || type === 'MEDICAL'
        ? pick(rand, ['P1', 'P2'] as const)
        : pick(rand, ['P2', 'P3', 'P3', 'P4'] as const);
    const createdBy = agencyId === 1 ? 'dispatcher.north' : 'dispatcher.south';
    const incident: MockIncident = {
      id: state.seq.incident++,
      agencyId,
      type,
      priority,
      status: 'NEW',
      address: `${1 + Math.floor(rand() * 180)} ${pick(rand, STREETS)}`,
      description: pick(rand, DESCRIPTIONS[type]),
      createdAt: iso(minutesAgo * MIN),
      updatedAt: iso(minutesAgo * MIN),
      createdBy,
      version: 0,
      unitIds: [],
    };
    state.incidents.push(incident);
    audit({
      agencyId,
      at: incident.createdAt,
      actor: createdBy,
      action: 'INCIDENT_CREATED',
      entityType: 'INCIDENT',
      entityId: incident.id,
      details: `priority=${priority} type=${type}`,
    });

    if (status === 'NEW') continue;
    const step = Math.max(1, Math.min(minutesAgo - 1, 3));
    const unitsNeeded = status === 'CLOSED' ? 0 : 1;
    const at = iso((minutesAgo - step) * MIN);
    if (status === 'CLOSED') {
      const callSign = units.filter((u) => u.agencyId === agencyId)[Math.floor(rand() * 7)]!
        .callSign;
      audit({
        agencyId,
        at,
        actor: createdBy,
        action: 'UNIT_ASSIGNED',
        entityType: 'INCIDENT',
        entityId: incident.id,
        details: `unit=${callSign}`,
      });
      incident.status = 'CLOSED';
      incident.version = 3;
      incident.updatedAt = iso((minutesAgo - 25) * MIN);
      audit({
        agencyId,
        at: incident.updatedAt,
        actor: createdBy,
        action: 'STATUS_CHANGED',
        entityType: 'INCIDENT',
        entityId: incident.id,
        details: 'DISPATCHED -> CLOSED',
      });
      continue;
    }
    for (let k = 0; k < unitsNeeded; k++) {
      const unit = freeUnit(agencyId);
      if (!unit) break;
      unit.status = status === 'ON_SCENE' ? 'ON_SCENE' : 'EN_ROUTE';
      unit.incidentId = incident.id;
      unit.updatedAt = at;
      incident.unitIds.push(unit.id);
      audit({
        agencyId,
        at,
        actor: createdBy,
        action: 'UNIT_ASSIGNED',
        entityType: 'INCIDENT',
        entityId: incident.id,
        details: `unit=${unit.callSign}`,
      });
    }
    incident.status = status;
    incident.version = status === 'ON_SCENE' ? 2 : 1;
    incident.updatedAt = at;
    audit({
      agencyId,
      at,
      actor: createdBy,
      action: 'STATUS_CHANGED',
      entityType: 'INCIDENT',
      entityId: incident.id,
      details: status === 'ON_SCENE' ? 'DISPATCHED -> ON_SCENE' : 'NEW -> DISPATCHED',
    });
  }

  for (const incident of state.incidents) {
    if (incident.status === 'CLOSED' || (incident.priority !== 'P1' && incident.priority !== 'P2'))
      continue;
    state.notifications.push({
      id: state.seq.notification++,
      agencyId: incident.agencyId,
      userId: null,
      priority: incident.priority,
      message: `${incident.priority} ${incident.type} at ${incident.address}`,
      incidentId: incident.id,
      createdAt: incident.createdAt,
      read: false,
    });
  }

  return state;
}
