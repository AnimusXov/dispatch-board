import { act, screen, waitFor, within } from '@testing-library/react';
import { http, HttpResponse } from 'msw';
import { describe, expect, it } from 'vitest';
import { queryKeys } from '../../api/queryKeys';
import type { Incident } from '../../api/types';
import { STALE_VERSION_MESSAGE } from '../../api/errorMessages';
import { db, incidentNumber } from '../../mocks/db';
import { server } from '../../mocks/server';
import { applyLiveMessage } from '../../realtime/cacheUpdates';
import type { ConnectRealtime, RealtimeOptions } from '../../realtime/types';
import { makeIncident } from '../../test/factories';
import { renderApp, signInAs } from '../../test/utils';

const openNorth = () => db.incidents.filter((i) => i.agencyId === 1 && i.status !== 'CLOSED');

async function waitForBoard() {
  await screen.findByRole('heading', { name: 'Incident queue' });
  const queue = await screen.findByRole('table', { name: /incident queue/i });
  await screen.findByRole('table', { name: /units and their status/i });
  return queue;
}

describe('dispatch board', () => {
  it('renders open incidents and the units of the agency', async () => {
    signInAs('dispatcher.north');
    renderApp();
    const queue = await waitForBoard();

    const open = openNorth();
    const rows = within(queue).getAllByRole('row').slice(1); // minus header
    expect(rows).toHaveLength(open.length);
    const newest = [...open].sort((a, b) => b.createdAt.localeCompare(a.createdAt))[0]!;
    expect(within(rows[0]!).getByText(incidentNumber(newest))).toBeInTheDocument();
    // closed incidents are not shown by default
    expect(within(queue).queryByText('Closed')).not.toBeInTheDocument();

    const units = screen.getByRole('table', { name: /units and their status/i });
    expect(within(units).getByText('N-11')).toBeInTheDocument();
    expect(within(units).getByText('N-18')).toBeInTheDocument();
    expect(within(units).queryByText('S-21')).not.toBeInTheDocument(); // other agency
  });

  it('lets a dispatcher create an incident, with validation', async () => {
    signInAs('dispatcher.north');
    const { user } = renderApp();
    await waitForBoard();

    await user.click(screen.getByRole('button', { name: '+ New incident' }));
    const dialog = await screen.findByRole('dialog', { name: 'New incident' });

    // Client-side validation
    await user.click(within(dialog).getByRole('button', { name: 'Create incident' }));
    expect(within(dialog).getByText('Choose an incident type.')).toBeInTheDocument();
    expect(within(dialog).getByText(/address must be 3–200/i)).toBeInTheDocument();

    await user.selectOptions(within(dialog).getByLabelText('Type'), 'FIRE');
    await user.selectOptions(within(dialog).getByLabelText('Priority'), 'P1');
    await user.type(within(dialog).getByLabelText('Address'), '5 Mill Road');
    await user.type(within(dialog).getByLabelText('Description'), 'Smoke from roof');
    await user.click(within(dialog).getByRole('button', { name: 'Create incident' }));

    await waitFor(() => expect(screen.queryByRole('dialog')).not.toBeInTheDocument());
    const created = db.incidents.find((i) => i.address === '5 Mill Road')!;
    expect(created).toBeDefined();
    const queue = screen.getByRole('table', { name: /incident queue/i });
    const row = within(queue).getByTestId(`incident-row-${created.id}`);
    expect(row).toHaveTextContent(incidentNumber(created));
    expect(row).toHaveTextContent('New');
    // the new incident opens in the detail drawer
    expect(
      await screen.findByRole('complementary', { name: incidentNumber(created) }),
    ).toBeInTheDocument();
  });

  it('shows server-side validation errors on the fields', async () => {
    signInAs('dispatcher.north');
    server.use(
      http.post('/api/incidents', () =>
        HttpResponse.json(
          {
            type: 'about:blank',
            title: 'Bad Request',
            status: 400,
            detail: 'Validation failed',
            errors: { address: 'address is outside the agency area' },
          },
          { status: 400, headers: { 'Content-Type': 'application/problem+json' } },
        ),
      ),
    );
    const { user } = renderApp();
    await waitForBoard();
    await user.click(screen.getByRole('button', { name: '+ New incident' }));
    const dialog = await screen.findByRole('dialog', { name: 'New incident' });
    await user.selectOptions(within(dialog).getByLabelText('Type'), 'TRAFFIC');
    await user.selectOptions(within(dialog).getByLabelText('Priority'), 'P3');
    await user.type(within(dialog).getByLabelText('Address'), '1 Nowhere Lane');
    await user.click(within(dialog).getByRole('button', { name: 'Create incident' }));

    expect(
      await within(dialog).findByText('address is outside the agency area'),
    ).toBeInTheDocument();
    expect(within(dialog).getByLabelText('Address')).toHaveAttribute('aria-invalid', 'true');
    expect(within(dialog).getByRole('alert')).toHaveTextContent(/correct the highlighted fields/i);
  });

  it('closes the dialog with Escape and returns focus to the trigger', async () => {
    signInAs('dispatcher.north');
    const { user } = renderApp();
    await waitForBoard();
    const trigger = screen.getByRole('button', { name: '+ New incident' });
    await user.click(trigger);
    const dialog = await screen.findByRole('dialog', { name: 'New incident' });
    expect(within(dialog).getByLabelText('Type')).toHaveFocus();
    await user.keyboard('{Escape}');
    expect(screen.queryByRole('dialog')).not.toBeInTheDocument();
    expect(trigger).toHaveFocus();
  });

  it('applies a live STOMP message to the list without refetching', async () => {
    signInAs('dispatcher.north');
    let live: RealtimeOptions | undefined;
    const fakeConnect: ConnectRealtime = (options) => {
      live = options;
      options.onStateChange('connected');
      return () => {};
    };
    const { queryClient } = renderApp({ connectRealtime: fakeConnect });
    const queue = await waitForBoard();
    expect(screen.getByText('Live')).toBeInTheDocument();
    let listRequests = 0;
    server.events.on('request:start', ({ request }) => {
      if (new URL(request.url).pathname === '/api/incidents') listRequests++;
    });

    const pushed = makeIncident({
      id: 4242,
      number: 'INC-2026-004242',
      address: '1 Harbor Avenue',
      createdAt: new Date().toISOString(),
    });
    act(() => live!.onMessage({ type: 'INCIDENT_CREATED', payload: pushed }));
    const row = await within(queue).findByTestId('incident-row-4242');
    expect(row).toHaveTextContent('INC-2026-004242');
    expect(row).toHaveClass('is-new'); // briefly highlighted

    // Same path, calling the cache-update function directly:
    act(() =>
      applyLiveMessage(queryClient, {
        type: 'INCIDENT_UPDATED',
        payload: { ...pushed, status: 'CLOSED', version: 1 },
      }),
    );
    await waitFor(() =>
      expect(within(queue).queryByTestId('incident-row-4242')).not.toBeInTheDocument(),
    );
    expect(queryClient.getQueryData<Incident>(queryKeys.incidents.detail(4242))?.status).toBe(
      'CLOSED',
    );
    // Both changes came from the cache patch, not from the network.
    expect(listRequests).toBe(0);
    server.events.removeAllListeners();
  });

  it('reports a stale version (409) and reloads the incident', async () => {
    signInAs('dispatcher.north');
    const target = db.incidents.find((i) => i.agencyId === 1 && i.status === 'NEW')!;
    const { user } = renderApp({ route: `/?incident=${target.id}` });
    const drawer = await screen.findByRole('complementary', { name: incidentNumber(target) });
    await within(drawer).findByRole('button', { name: 'Mark dispatched' });

    // Someone else changes the incident behind our back.
    target.priority = 'P4';
    target.version += 5;

    await user.click(within(drawer).getByRole('button', { name: 'Mark dispatched' }));

    expect(await within(drawer).findByRole('alert')).toHaveTextContent(STALE_VERSION_MESSAGE);
    // reloaded: the drawer now shows the other user's change
    await waitFor(() => expect(within(drawer).getByLabelText('Priority')).toHaveValue('P4'));
    expect(within(drawer).getByText(String(target.version))).toBeInTheDocument();
  });

  it('assigns an available unit and shows UNIT_BUSY when it was taken', async () => {
    signInAs('dispatcher.north');
    const target = db.incidents.find((i) => i.agencyId === 1 && i.status === 'NEW')!;
    const spare = db.units.find((u) => u.callSign === 'N-17')!;
    db.incidents.forEach((i) => (i.unitIds = i.unitIds.filter((id) => id !== spare.id)));
    Object.assign(spare, { status: 'AVAILABLE', incidentId: null });
    const { user } = renderApp({ route: `/?incident=${target.id}` });
    const drawer = await screen.findByRole('complementary', { name: incidentNumber(target) });
    const picker = await within(drawer).findByLabelText('Assign unit');
    await waitFor(() => expect(within(picker).getAllByRole('option').length).toBeGreaterThan(1));

    const n12 = db.units.find((u) => u.callSign === 'N-12')!;
    await user.selectOptions(picker, String(n12.id));
    n12.status = 'EN_ROUTE'; // grabbed by another dispatcher meanwhile
    await user.click(within(drawer).getByRole('button', { name: 'Assign' }));
    expect(await within(drawer).findByRole('alert')).toHaveTextContent(/no longer available/i);

    // The units list was refetched: N-12 is gone from the picker.
    await waitFor(() =>
      expect(within(picker).queryByRole('option', { name: 'N-12' })).not.toBeInTheDocument(),
    );
    await user.selectOptions(picker, String(spare.id));
    await user.click(within(drawer).getByRole('button', { name: 'Assign' }));
    const assigned = within(drawer).getByRole('heading', { name: 'Assigned units' }).parentElement!;
    expect(await within(assigned).findByText('N-17')).toBeInTheDocument();
    expect(within(drawer).getAllByText('Dispatched').length).toBeGreaterThan(0);
  });
});

describe('officer view', () => {
  it('hides "New incident" and allows status changes only for the own unit', async () => {
    signInAs('officer.north');
    const { user } = renderApp();
    await waitForBoard();

    expect(screen.queryByRole('button', { name: '+ New incident' })).not.toBeInTheDocument();
    expect(screen.queryByRole('link', { name: 'Audit log' })).not.toBeInTheDocument();

    const menus = screen.getAllByRole('button', { name: /change status of/i });
    expect(menus).toHaveLength(1);
    expect(menus[0]).toHaveAccessibleName('Change status of N-12');

    await user.click(menus[0]!);
    const menu = screen.getByRole('menu', { name: 'Change status of N-12' });
    await user.click(within(menu).getByRole('menuitem', { name: 'Out of service' }));

    const row = screen.getByTestId('unit-row-N-12');
    await waitFor(() => expect(row).toHaveTextContent('Out of service'));
    expect(db.units.find((u) => u.callSign === 'N-12')!.status).toBe('OUT_OF_SERVICE');
  });

  it('sees incident details read-only', async () => {
    signInAs('officer.north');
    const target = db.incidents.find((i) => i.agencyId === 1 && i.status === 'NEW')!;
    renderApp({ route: `/?incident=${target.id}` });
    const drawer = await screen.findByRole('complementary', { name: incidentNumber(target) });
    expect(
      within(drawer).queryByRole('button', { name: 'Mark dispatched' }),
    ).not.toBeInTheDocument();
    expect(within(drawer).queryByLabelText('Assign unit')).not.toBeInTheDocument();
    expect(within(drawer).getByLabelText('Priority')).toBeDisabled();
  });
});
