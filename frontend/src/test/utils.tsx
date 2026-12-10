import { QueryClient } from '@tanstack/react-query';
import { render } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { MemoryRouter } from 'react-router';
import { App } from '../App';
import { tokenStore } from '../auth/tokenStore';
import { db, issueToken } from '../mocks/db';
import type { ConnectRealtime } from '../realtime/types';

export function createTestQueryClient(): QueryClient {
  return new QueryClient({
    defaultOptions: {
      queries: { retry: false, gcTime: Infinity, staleTime: 0 },
      mutations: { retry: false },
    },
  });
}

/** A realtime connection that reports "connected" and does nothing else. */
export const noopRealtime: ConnectRealtime = ({ onStateChange }) => {
  onStateChange('connected');
  return () => {};
};

/** Signs in without going through the login form. */
export function signInAs(username: string) {
  const user = db.users.find((u) => u.username === username);
  if (!user) throw new Error(`No demo user ${username}`);
  tokenStore.set(issueToken(user));
  return user;
}

export function renderApp({
  route = '/',
  connectRealtime = noopRealtime,
}: { route?: string; connectRealtime?: ConnectRealtime } = {}) {
  const queryClient = createTestQueryClient();
  const user = userEvent.setup();
  const view = render(
    <MemoryRouter initialEntries={[route]}>
      <App queryClient={queryClient} connectRealtime={connectRealtime} />
    </MemoryRouter>,
  );
  return { ...view, queryClient, user };
}
