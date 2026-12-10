import { QueryClientProvider } from '@tanstack/react-query';
import { act, renderHook, waitFor } from '@testing-library/react';
import type { ReactNode } from 'react';
import { describe, expect, it } from 'vitest';
import type { IncidentFilters } from '../domain/filters';
import { db } from '../mocks/db';
import { server } from '../mocks/server';
import { createTestQueryClient, signInAs } from '../test/utils';
import { useIncidentList } from './queries';

const ALL: IncidentFilters = { statuses: [], priorities: [], types: [], q: '' };

function wrapper({ children }: { children: ReactNode }) {
  return <QueryClientProvider client={createTestQueryClient()}>{children}</QueryClientProvider>;
}

describe('useIncidentList (keyset "load more")', () => {
  it('follows nextCursor until the server says there is no more', async () => {
    signInAs('dispatcher.north');
    const requested: string[] = [];
    server.events.on('request:start', ({ request }) => {
      if (request.url.includes('/api/incidents')) requested.push(request.url);
    });
    const total = db.incidents.filter((i) => i.agencyId === 1).length;
    expect(total).toBeGreaterThan(50);

    const { result } = renderHook(() => useIncidentList(ALL), { wrapper });

    await waitFor(() => expect(result.current.isSuccess).toBe(true));
    expect(result.current.data?.pages[0]?.items).toHaveLength(50);
    expect(result.current.hasNextPage).toBe(true);
    expect(requested[0]).not.toContain('cursor=');

    await act(() => result.current.fetchNextPage());

    await waitFor(() => expect(result.current.data?.pages).toHaveLength(2));
    const ids = result.current.data!.pages.flatMap((p) => p.items.map((i) => i.id));
    expect(ids).toHaveLength(total);
    expect(new Set(ids).size).toBe(total); // no duplicates across pages
    expect(result.current.hasNextPage).toBe(false);
    expect(requested[1]).toContain('cursor=');
    server.events.removeAllListeners();
  });

  it('sends filters to the server', async () => {
    signInAs('dispatcher.north');
    const { result } = renderHook(
      () => useIncidentList({ ...ALL, statuses: ['NEW'], priorities: [] }),
      { wrapper },
    );
    await waitFor(() => expect(result.current.isSuccess).toBe(true));
    const items = result.current.data!.pages[0]!.items;
    expect(items.length).toBeGreaterThan(0);
    expect(items.every((i) => i.status === 'NEW')).toBe(true);
    expect(result.current.hasNextPage).toBe(false);
  });
});
