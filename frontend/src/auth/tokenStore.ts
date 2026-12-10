/**
 * Holds the JWT in memory, mirrored to sessionStorage so a page reload in the
 * same tab keeps the session, while closing the tab ends it. sessionStorage is
 * not shared between tabs and is cleared with the tab, which is the right
 * trade-off for a shared dispatch workstation. (An httpOnly cookie would be
 * stronger against XSS, but the contract specifies bearer tokens.)
 */
const STORAGE_KEY = 'dispatch.token';

let token: string | null = readInitial();
const listeners = new Set<(token: string | null) => void>();

function readInitial(): string | null {
  try {
    return typeof sessionStorage === 'undefined' ? null : sessionStorage.getItem(STORAGE_KEY);
  } catch {
    return null;
  }
}

export const tokenStore = {
  get(): string | null {
    return token;
  },
  set(next: string | null): void {
    token = next;
    try {
      if (next) sessionStorage.setItem(STORAGE_KEY, next);
      else sessionStorage.removeItem(STORAGE_KEY);
    } catch {
      // Storage can be unavailable (private mode, quotas); memory still works.
    }
    listeners.forEach((l) => l(next));
  },
  subscribe(listener: (token: string | null) => void): () => void {
    listeners.add(listener);
    return () => listeners.delete(listener);
  },
};
