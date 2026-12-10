import { screen, waitFor } from '@testing-library/react';
import { http, HttpResponse } from 'msw';
import { describe, expect, it } from 'vitest';
import { tokenStore } from '../../auth/tokenStore';
import { server } from '../../mocks/server';
import { renderApp, signInAs } from '../../test/utils';

describe('login flow', () => {
  it('redirects to login, signs in and shows the board', async () => {
    const { user } = renderApp({ route: '/' });

    expect(await screen.findByRole('heading', { name: 'CAD Dispatch' })).toBeInTheDocument();
    expect(screen.getByText(/demo accounts/i)).toBeInTheDocument();

    await user.type(screen.getByLabelText('Username'), 'dispatcher.north');
    await user.type(screen.getByLabelText('Password'), 'demo123');
    await user.click(screen.getByRole('button', { name: 'Sign in' }));

    expect(await screen.findByRole('heading', { name: 'Incident queue' })).toBeInTheDocument();
    expect(screen.getByText('North County PD')).toBeInTheDocument();
    expect(screen.getByText('Anna Kowalska')).toBeInTheDocument();
    expect(tokenStore.get()).toMatch(/^mock\./);
    expect(sessionStorage.getItem('dispatch.token')).toBe(tokenStore.get());
  });

  it('shows an error for bad credentials', async () => {
    const { user } = renderApp({ route: '/login' });
    await user.type(await screen.findByLabelText('Username'), 'dispatcher.north');
    await user.type(screen.getByLabelText('Password'), 'wrong');
    await user.click(screen.getByRole('button', { name: 'Sign in' }));
    expect(await screen.findByRole('alert')).toHaveTextContent('Invalid username or password.');
    expect(tokenStore.get()).toBeNull();
  });

  it('signs out', async () => {
    signInAs('dispatcher.north');
    const { user } = renderApp();
    await user.click(await screen.findByRole('button', { name: 'Sign out' }));
    expect(await screen.findByLabelText('Username')).toBeInTheDocument();
    expect(sessionStorage.getItem('dispatch.token')).toBeNull();
  });

  it('returns to the login page when the server answers 401', async () => {
    signInAs('dispatcher.north');
    server.use(
      http.get('/api/units', () =>
        HttpResponse.json(
          { title: 'Unauthorized', status: 401, detail: 'Token expired' },
          { status: 401, headers: { 'Content-Type': 'application/problem+json' } },
        ),
      ),
    );
    renderApp();
    expect(await screen.findByText(/your session has expired/i)).toBeInTheDocument();
    await waitFor(() => expect(tokenStore.get()).toBeNull());
  });
});
