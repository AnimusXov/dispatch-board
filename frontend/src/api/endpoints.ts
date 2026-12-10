/** Typed functions for every endpoint in docs/api-contract.md. */
import { z } from 'zod/mini';
import { buildIncidentQuery, type IncidentFilters } from '../domain/filters';
import { request } from './client';
import {
  auditEntrySchema,
  incidentSchema,
  loginResponseSchema,
  notificationSchema,
  pageSchema,
  unitSchema,
  userSchema,
  type CreateIncidentRequest,
  type UnitStatus,
  type UpdateIncidentRequest,
} from './types';

const id = (n: number) => encodeURIComponent(String(n));

export const authApi = {
  login: (username: string, password: string) =>
    request('/api/auth/login', {
      method: 'POST',
      body: { username, password },
      schema: loginResponseSchema,
      anonymous: true,
    }),
  me: (signal?: AbortSignal) => request('/api/auth/me', { schema: userSchema, signal }),
};

export const incidentsApi = {
  list: (filters: IncidentFilters, cursor?: string | null, signal?: AbortSignal) =>
    request('/api/incidents', {
      query: buildIncidentQuery(filters, cursor),
      schema: pageSchema(incidentSchema),
      signal,
    }),
  get: (incidentId: number, signal?: AbortSignal) =>
    request(`/api/incidents/${id(incidentId)}`, { schema: incidentSchema, signal }),
  create: (body: CreateIncidentRequest) =>
    request('/api/incidents', { method: 'POST', body, schema: incidentSchema }),
  update: (incidentId: number, body: UpdateIncidentRequest) =>
    request(`/api/incidents/${id(incidentId)}`, { method: 'PATCH', body, schema: incidentSchema }),
  assign: (incidentId: number, unitId: number) =>
    request(`/api/incidents/${id(incidentId)}/assignments`, {
      method: 'POST',
      body: { unitId },
      schema: incidentSchema,
    }),
  unassign: (incidentId: number, unitId: number) =>
    request(`/api/incidents/${id(incidentId)}/assignments/${id(unitId)}`, {
      method: 'DELETE',
      schema: incidentSchema,
    }),
  audit: (incidentId: number, signal?: AbortSignal) =>
    request(`/api/incidents/${id(incidentId)}/audit`, {
      schema: z.array(auditEntrySchema),
      signal,
    }),
};

export const unitsApi = {
  list: (signal?: AbortSignal) => request('/api/units', { schema: z.array(unitSchema), signal }),
  setStatus: (unitId: number, status: UnitStatus) =>
    request(`/api/units/${id(unitId)}/status`, {
      method: 'PATCH',
      body: { status },
      schema: unitSchema,
    }),
};

export const AUDIT_PAGE_SIZE = 25;

export const auditApi = {
  list: (cursor: string | null, size = AUDIT_PAGE_SIZE, signal?: AbortSignal) => {
    const params = new URLSearchParams({ size: String(size) });
    if (cursor) params.set('cursor', cursor);
    return request('/api/audit', {
      query: params.toString(),
      schema: pageSchema(auditEntrySchema),
      signal,
    });
  },
};

export const notificationsApi = {
  list: (signal?: AbortSignal) =>
    request('/api/notifications', { schema: z.array(notificationSchema), signal }),
  markRead: (notificationId: number) =>
    request(`/api/notifications/${id(notificationId)}/read`, { method: 'POST' }),
};
