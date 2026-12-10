import { createStore } from '../hooks/createStore';

export type ToastTone = 'info' | 'success' | 'error' | 'critical';

export interface Toast {
  id: number;
  tone: ToastTone;
  title: string;
  body?: string;
  incidentId?: number | null;
}

export const toastStore = createStore<Toast[]>([]);
let nextId = 1;

const DURATION: Record<ToastTone, number> = {
  info: 5_000,
  success: 4_000,
  error: 8_000,
  critical: 15_000,
};

export function showToast(toast: Omit<Toast, 'id'>): number {
  const id = nextId++;
  toastStore.set((list) => [...list.slice(-4), { ...toast, id }]);
  setTimeout(() => dismissToast(id), DURATION[toast.tone]);
  return id;
}

export function dismissToast(id: number): void {
  toastStore.set((list) => list.filter((t) => t.id !== id));
}
