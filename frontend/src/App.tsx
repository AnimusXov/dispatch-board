import { QueryClientProvider, type QueryClient } from '@tanstack/react-query';
import { Navigate, Route, Routes } from 'react-router';
import { AuthProvider } from './auth/AuthContext';
import { RequireAuth } from './auth/RequireAuth';
import { AppLayout } from './components/AppLayout';
import { AuditLogPage } from './features/audit/AuditLogPage';
import { BoardPage } from './features/board/BoardPage';
import { LoginPage } from './features/login/LoginPage';
import { RealtimeProvider } from './realtime/RealtimeProvider';
import type { ConnectRealtime } from './realtime/types';

interface AppProps {
  queryClient: QueryClient;
  /** Injected so tests and the mock mode can replace the STOMP connection. */
  connectRealtime: ConnectRealtime;
}

export function App({ queryClient, connectRealtime }: AppProps) {
  return (
    <QueryClientProvider client={queryClient}>
      <AuthProvider>
        <RealtimeProvider connect={connectRealtime}>
          <Routes>
            <Route path="/login" element={<LoginPage />} />
            <Route
              element={
                <RequireAuth>
                  <AppLayout />
                </RequireAuth>
              }
            >
              <Route index element={<BoardPage />} />
              <Route path="audit" element={<AuditLogPage />} />
            </Route>
            <Route path="*" element={<Navigate to="/" replace />} />
          </Routes>
        </RealtimeProvider>
      </AuthProvider>
    </QueryClientProvider>
  );
}
