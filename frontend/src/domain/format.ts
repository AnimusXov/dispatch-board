import type { IncidentStatus, IncidentType, UnitStatus } from '../api/types';

/** Compact elapsed time for an operational board: "now", "4 min", "2 h 05", "3 d". */
export function formatAge(fromIso: string, now: number): string {
  const ms = now - Date.parse(fromIso);
  if (!Number.isFinite(ms)) return '—';
  const minutes = Math.floor(Math.max(0, ms) / 60_000);
  if (minutes < 1) return 'now';
  if (minutes < 60) return `${minutes} min`;
  const hours = Math.floor(minutes / 60);
  if (hours < 24) return `${hours} h ${String(minutes % 60).padStart(2, '0')}`;
  return `${Math.floor(hours / 24)} d`;
}

const timeFmt = new Intl.DateTimeFormat('en-GB', {
  hour: '2-digit',
  minute: '2-digit',
  second: '2-digit',
});
const dateTimeFmt = new Intl.DateTimeFormat('en-GB', {
  year: 'numeric',
  month: 'short',
  day: '2-digit',
  hour: '2-digit',
  minute: '2-digit',
  second: '2-digit',
});

export function formatTime(iso: string): string {
  const d = new Date(iso);
  return Number.isNaN(d.getTime()) ? iso : timeFmt.format(d);
}

export function formatDateTime(iso: string): string {
  const d = new Date(iso);
  return Number.isNaN(d.getTime()) ? iso : dateTimeFmt.format(d);
}

const humanize = (s: string) => s.charAt(0) + s.slice(1).toLowerCase().replace(/_/g, ' ');

export const incidentStatusLabel = (s: IncidentStatus): string =>
  s === 'ON_SCENE' ? 'On scene' : humanize(s);
export const unitStatusLabel = (s: UnitStatus): string =>
  s === 'OUT_OF_SERVICE' ? 'Out of service' : s === 'EN_ROUTE' ? 'En route' : humanize(s);
export const incidentTypeLabel = (t: IncidentType): string => humanize(t);
export const auditActionLabel = (a: string): string => humanize(a);
