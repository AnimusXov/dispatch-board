/**
 * Wire types for the dispatch API (see docs/api-contract.md).
 *
 * Every response is validated with zod at the boundary, so a contract drift
 * (renamed field, new enum value) fails loudly in one place instead of
 * leaking `undefined` into the UI.
 */
import { z } from 'zod/mini';

export const INCIDENT_TYPES = [
  'MEDICAL',
  'FIRE',
  'TRAFFIC',
  'THEFT',
  'ASSAULT',
  'BURGLARY',
  'DISTURBANCE',
  'OTHER',
] as const;
export const PRIORITIES = ['P1', 'P2', 'P3', 'P4'] as const;
export const INCIDENT_STATUSES = ['NEW', 'DISPATCHED', 'ON_SCENE', 'CLOSED'] as const;
export const UNIT_STATUSES = ['AVAILABLE', 'EN_ROUTE', 'ON_SCENE', 'OUT_OF_SERVICE'] as const;
export const ROLES = ['DISPATCHER', 'OFFICER', 'ADMIN'] as const;
export const AUDIT_ACTIONS = [
  'INCIDENT_CREATED',
  'INCIDENT_UPDATED',
  'STATUS_CHANGED',
  'UNIT_ASSIGNED',
  'UNIT_UNASSIGNED',
  'UNIT_STATUS_CHANGED',
] as const;

export const incidentTypeSchema = z.enum(INCIDENT_TYPES);
export const prioritySchema = z.enum(PRIORITIES);
export const incidentStatusSchema = z.enum(INCIDENT_STATUSES);
export const unitStatusSchema = z.enum(UNIT_STATUSES);
export const roleSchema = z.enum(ROLES);

export type IncidentType = z.infer<typeof incidentTypeSchema>;
export type Priority = z.infer<typeof prioritySchema>;
export type IncidentStatus = z.infer<typeof incidentStatusSchema>;
export type UnitStatus = z.infer<typeof unitStatusSchema>;
export type Role = z.infer<typeof roleSchema>;

export const userSchema = z.object({
  id: z.number(),
  username: z.string(),
  displayName: z.string(),
  role: roleSchema,
  agencyId: z.number(),
  agencyName: z.string(),
  /** Only officers are linked to a unit. */
  unitId: z.nullish(z.number()),
});
export type User = z.infer<typeof userSchema>;

export const loginResponseSchema = z.object({
  token: z.string(),
  user: userSchema,
});
export type LoginResponse = z.infer<typeof loginResponseSchema>;

export const assignedUnitSchema = z.object({
  unitId: z.number(),
  callSign: z.string(),
  status: unitStatusSchema,
});
export type AssignedUnit = z.infer<typeof assignedUnitSchema>;

export const incidentSchema = z.object({
  id: z.number(),
  number: z.string(),
  type: incidentTypeSchema,
  priority: prioritySchema,
  status: incidentStatusSchema,
  address: z.string(),
  // The server may send null for an empty description; the UI always gets a string.
  description: z.pipe(
    z.nullish(z.string()),
    z.transform((d) => d ?? ''),
  ),
  createdAt: z.string(),
  updatedAt: z.string(),
  createdBy: z.string(),
  version: z.number(),
  assignedUnits: z.array(assignedUnitSchema),
});
export type Incident = z.infer<typeof incidentSchema>;

export function pageSchema<T extends z.ZodMiniType>(item: T) {
  return z.object({
    items: z.array(item),
    nextCursor: z.nullable(z.string()),
  });
}
export interface Page<T> {
  items: T[];
  nextCursor: string | null;
}

export const unitSchema = z.object({
  id: z.number(),
  callSign: z.string(),
  status: unitStatusSchema,
  incidentId: z.nullable(z.number()),
  incidentNumber: z.nullable(z.string()),
  updatedAt: z.string(),
});
export type Unit = z.infer<typeof unitSchema>;

export const auditEntrySchema = z.object({
  id: z.number(),
  at: z.string(),
  actor: z.string(),
  // Kept as string rather than enum: an unknown audit action should still render.
  action: z.string(),
  entityType: z.string(),
  entityId: z.number(),
  details: z.nullish(z.string()),
});
export type AuditEntry = z.infer<typeof auditEntrySchema>;

export const notificationSchema = z.object({
  id: z.number(),
  priority: prioritySchema,
  message: z.string(),
  incidentId: z.nullish(z.number()),
  createdAt: z.string(),
  read: z.boolean(),
});
export type Notification = z.infer<typeof notificationSchema>;

export const liveMessageSchema = z.discriminatedUnion('type', [
  z.object({ type: z.literal('INCIDENT_CREATED'), payload: incidentSchema }),
  z.object({ type: z.literal('INCIDENT_UPDATED'), payload: incidentSchema }),
  z.object({ type: z.literal('UNIT_UPDATED'), payload: unitSchema }),
  z.object({ type: z.literal('NOTIFICATION'), payload: notificationSchema }),
]);
export type LiveMessage = z.infer<typeof liveMessageSchema>;

/* Request bodies */

export interface CreateIncidentRequest {
  type: IncidentType;
  priority: Priority;
  address: string;
  description: string;
}

export interface UpdateIncidentRequest {
  status?: IncidentStatus;
  priority?: Priority;
  description?: string;
  version: number;
}
