import { useId, useState, type FormEvent } from 'react';
import { Navigate, useLocation, useNavigate } from 'react-router';
import { describeError } from '../../api/errorMessages';
import { isApiError } from '../../api/errors';
import { useAuth } from '../../auth/useAuth';

const DEMO_ACCOUNTS = [
  { username: 'dispatcher.north', role: 'Dispatcher, North County PD' },
  { username: 'officer.north', role: 'Officer (unit N-12), North County PD' },
  { username: 'admin.north', role: 'Admin, North County PD' },
  { username: 'dispatcher.south', role: 'Dispatcher, South Valley PD' },
];

export function LoginPage() {
  const { status, login, sessionExpired } = useAuth();
  const navigate = useNavigate();
  const location = useLocation();
  const from = (location.state as { from?: string } | null)?.from ?? '/';
  const [username, setUsername] = useState('');
  const [password, setPassword] = useState('');
  const [error, setError] = useState<string | null>(null);
  const [submitting, setSubmitting] = useState(false);
  const userId = useId();
  const passId = useId();

  if (status === 'authenticated') return <Navigate to={from} replace />;

  const onSubmit = async (e: FormEvent) => {
    e.preventDefault();
    if (!username.trim() || !password) {
      setError('Enter your username and password.');
      return;
    }
    setSubmitting(true);
    setError(null);
    try {
      await login(username.trim(), password);
      navigate(from, { replace: true });
    } catch (err) {
      setError(
        isApiError(err) && err.status === 401
          ? 'Invalid username or password.'
          : describeError(err),
      );
      setSubmitting(false);
    }
  };

  return (
    <div className="login">
      <main className="login__card">
        <div className="login__brand">
          <span className="topbar__logo" aria-hidden="true">
            ◆
          </span>
          <h1>CAD Dispatch</h1>
        </div>
        <p className="muted">Sign in to the dispatch board.</p>
        {sessionExpired && !error && (
          <div className="alert alert--warning" role="status">
            Your session has expired. Please sign in again.
          </div>
        )}
        {error && (
          <div className="alert alert--error" role="alert">
            {error}
          </div>
        )}
        <form className="form" onSubmit={onSubmit} noValidate>
          <div className="field">
            <label htmlFor={userId}>Username</label>
            <input
              id={userId}
              autoComplete="username"
              autoFocus
              value={username}
              onChange={(e) => setUsername(e.target.value)}
            />
          </div>
          <div className="field">
            <label htmlFor={passId}>Password</label>
            <input
              id={passId}
              type="password"
              autoComplete="current-password"
              value={password}
              onChange={(e) => setPassword(e.target.value)}
            />
          </div>
          <button type="submit" className="btn btn--primary btn--block" disabled={submitting}>
            {submitting ? 'Signing in…' : 'Sign in'}
          </button>
        </form>
        <section className="login__demo" aria-labelledby="demo-heading">
          <h2 id="demo-heading">Demo accounts</h2>
          <p className="muted">
            Password for all: <code>demo123</code>
          </p>
          <ul>
            {DEMO_ACCOUNTS.map((a) => (
              <li key={a.username}>
                <button
                  type="button"
                  className="link-btn mono"
                  onClick={() => setUsername(a.username)}
                >
                  {a.username}
                </button>{' '}
                <span className="muted">{a.role}</span>
              </li>
            ))}
          </ul>
        </section>
      </main>
    </div>
  );
}
