import { useQuery, useQueryClient } from '@tanstack/react-query';
import {
  useCallback,
  useEffect,
  useMemo,
  useState,
  useSyncExternalStore,
  type ReactNode,
} from 'react';
import { setUnauthorizedHandler } from '../api/client';
import { authApi } from '../api/endpoints';
import { queryKeys } from '../api/queryKeys';
import { AuthContext, type AuthContextValue, type AuthStatus } from './authContextValue';
import { tokenStore } from './tokenStore';

export function AuthProvider({ children }: { children: ReactNode }) {
  const queryClient = useQueryClient();
  const token = useSyncExternalStore(tokenStore.subscribe, tokenStore.get, tokenStore.get);
  const [sessionExpired, setSessionExpired] = useState(false);

  // Restores the session after a reload: the token survives in sessionStorage,
  // the user profile is re-read from the server.
  const me = useQuery({
    queryKey: queryKeys.me,
    queryFn: ({ signal }) => authApi.me(signal),
    enabled: token !== null,
    staleTime: Infinity,
    retry: false,
  });

  const logout = useCallback(() => {
    tokenStore.set(null);
    // Drop every cached server response: the next user must not see them.
    queryClient.clear();
  }, [queryClient]);

  useEffect(() => {
    setUnauthorizedHandler(() => {
      if (tokenStore.get() === null) return;
      setSessionExpired(true);
      logout();
    });
    return () => setUnauthorizedHandler(null);
  }, [logout]);

  const login = useCallback(
    async (username: string, password: string) => {
      const result = await authApi.login(username, password);
      queryClient.clear();
      queryClient.setQueryData(queryKeys.me, result.user);
      setSessionExpired(false);
      tokenStore.set(result.token);
      return result.user;
    },
    [queryClient],
  );

  const value = useMemo<AuthContextValue>(() => {
    let status: AuthStatus;
    if (token === null) status = 'anonymous';
    else if (me.data) status = 'authenticated';
    else if (me.isError) status = 'error';
    else status = 'loading';
    return {
      status,
      user: token !== null ? (me.data ?? null) : null,
      token,
      sessionExpired,
      login,
      logout,
      retry: () => void me.refetch(),
    };
  }, [token, me, sessionExpired, login, logout]);

  return <AuthContext.Provider value={value}>{children}</AuthContext.Provider>;
}
