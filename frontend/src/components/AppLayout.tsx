import { NavLink, Outlet } from 'react-router';
import { useCurrentUser, useAuth } from '../auth/useAuth';
import { canViewAuditLog } from '../domain/transitions';
import { NotificationBell } from '../features/notifications/NotificationBell';
import { ConnectionIndicator } from './ConnectionIndicator';
import { Toaster } from './Toaster';

export function AppLayout() {
  const user = useCurrentUser();
  const { logout } = useAuth();
  return (
    <div className="app">
      <a className="skip-link" href="#main">
        Skip to main content
      </a>
      <header className="topbar">
        <div className="topbar__brand">
          <span className="topbar__logo" aria-hidden="true">
            ◆
          </span>
          <span className="topbar__title">CAD Dispatch</span>
          <span className="topbar__agency">{user.agencyName}</span>
        </div>
        <nav className="topbar__nav" aria-label="Main">
          <NavLink to="/" end>
            Board
          </NavLink>
          {canViewAuditLog(user) && <NavLink to="/audit">Audit log</NavLink>}
        </nav>
        <div className="topbar__right">
          <ConnectionIndicator />
          <NotificationBell />
          <div className="topbar__user">
            <span className="topbar__name">{user.displayName}</span>
            <span className="role-tag">{user.role}</span>
          </div>
          <button type="button" className="btn btn--ghost" onClick={logout}>
            Sign out
          </button>
        </div>
      </header>
      <main id="main" className="app__main" tabIndex={-1}>
        <Outlet />
      </main>
      <Toaster />
    </div>
  );
}
