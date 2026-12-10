import { createStore, useStore } from '../hooks/createStore';

/** Ids of incidents that just arrived live, briefly highlighted on the board. */
const highlightStore = createStore<ReadonlySet<number>>(new Set());

export const HIGHLIGHT_MS = 8_000;

export function highlightIncident(id: number): void {
  highlightStore.set((prev) => new Set(prev).add(id));
  setTimeout(() => {
    highlightStore.set((prev) => {
      const next = new Set(prev);
      next.delete(id);
      return next;
    });
  }, HIGHLIGHT_MS);
}

export function useHighlightedIncidents(): ReadonlySet<number> {
  return useStore(highlightStore);
}
