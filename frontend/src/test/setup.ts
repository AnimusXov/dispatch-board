import '@testing-library/jest-dom/vitest';
import { cleanup } from '@testing-library/react';
import { afterAll, afterEach, beforeAll, beforeEach } from 'vitest';
import { tokenStore } from '../auth/tokenStore';
import { toastStore } from '../components/toastStore';
import { resetDb } from '../mocks/db';
import { server } from '../mocks/server';

beforeAll(() => server.listen({ onUnhandledRequest: 'error' }));

beforeEach(() => {
  resetDb();
  sessionStorage.clear();
  tokenStore.set(null);
  toastStore.set([]);
});

afterEach(() => {
  cleanup();
  server.resetHandlers();
});

afterAll(() => server.close());
