import { QueryClient } from '@tanstack/react-query';
import { isApiError } from './api/errors';

export function createQueryClient(): QueryClient {
  return new QueryClient({
    defaultOptions: {
      queries: {
        // Live updates keep the cache fresh; refetch on focus/reconnect is the safety net.
        staleTime: 30_000,
        retry: (failureCount, error) => {
          // 4xx won't fix itself by retrying.
          if (isApiError(error) && error.status >= 400 && error.status < 500) return false;
          return failureCount < 2;
        },
      },
      mutations: { retry: false },
    },
  });
}
