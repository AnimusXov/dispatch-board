import type { ReactNode } from 'react';
import { Navigate, useLocation } from 'react-router';
import { useAuth } from './useAuth';

export function RequireAuth({ children }: { children: ReactNode }) {
  const { status, retry, logout } = useAuth();
  const location = useLocation();

  if (status === 'anonymous') {
    return <Navigate to="/login" replace state={{ from: location.pathname + location.search }} />;
  }
  if (status === 'loading') {
    return (
      <div className="splash" role="status">
        Loading session…
      </div>
    );
  }
  if (status === 'error') {
    return (
      <div className="splash" role="alert">
        <p>Cannot reach the dispatch server.</p>
        <div className="splash__actions">
          <button type="button" className="btn btn--primary" onClick={retry}>
            Retry
          </button>
          <button type="button" className="btn" onClick={logout}>
            Sign out
          </button>
        </div>
      </div>
    );
  }
  return <>{children}</>;
}
