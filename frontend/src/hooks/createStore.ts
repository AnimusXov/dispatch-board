import { useSyncExternalStore } from 'react';

/** A minimal external store for UI-only state that lives outside React (toasts, highlights). */
export function createStore<T>(initial: T) {
  let state = initial;
  const listeners = new Set<() => void>();
  return {
    get: () => state,
    set(update: T | ((prev: T) => T)) {
      state = typeof update === 'function' ? (update as (prev: T) => T)(state) : update;
      listeners.forEach((l) => l());
    },
    subscribe(listener: () => void) {
      listeners.add(listener);
      return () => {
        listeners.delete(listener);
      };
    },
  };
}

export function useStore<T>(store: ReturnType<typeof createStore<T>>): T {
  return useSyncExternalStore(store.subscribe, store.get, store.get);
}
