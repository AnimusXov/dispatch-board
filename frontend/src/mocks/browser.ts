import { setupWorker } from 'msw/browser';
import { db } from './db';
import { createIncident } from './handlers';
import { handlers } from './handlers';
import type { IncidentType, Priority } from '../api/types';

export const worker = setupWorker(...handlers);

const SIMULATED_CALLS: {
  type: IncidentType;
  priority: Priority;
  address: string;
  description: string;
}[] = [
  {
    type: 'TRAFFIC',
    priority: 'P2',
    address: '40 Station Road',
    description: 'Van overturned, driver trapped',
  },
  {
    type: 'DISTURBANCE',
    priority: 'P3',
    address: '7 Market Square',
    description: 'Argument escalating outside shop',
  },
  {
    type: 'FIRE',
    priority: 'P1',
    address: '118 Industrial Park Road',
    description: 'Warehouse alarm, smoke visible',
  },
  {
    type: 'THEFT',
    priority: 'P4',
    address: '3 Cedar Way',
    description: 'Parcel taken from porch, caller has video',
  },
  {
    type: 'MEDICAL',
    priority: 'P1',
    address: '61 Lakeview Boulevard',
    description: 'Child not breathing, CPR advised',
  },
];

/**
 * Demo only: another "call taker" creates an incident every so often, so live
 * updates, highlights and P1 toasts can be seen without a second browser.
 */
export function startSimulatedActivity(intervalMs = 90_000): () => void {
  let n = 0;
  const timer = setInterval(() => {
    const call = SIMULATED_CALLS[n++ % SIMULATED_CALLS.length]!;
    for (const agency of db.agencies) {
      createIncident(agency.id === 1 ? 'calltaker.north' : 'calltaker.south', agency.id, call);
    }
  }, intervalMs);
  return () => clearInterval(timer);
}
