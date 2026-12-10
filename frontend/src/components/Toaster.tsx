import { useNavigate } from 'react-router';
import { useStore } from '../hooks/createStore';
import { dismissToast, toastStore } from './toastStore';

export function Toaster() {
  const toasts = useStore(toastStore);
  const navigate = useNavigate();
  return (
    <div className="toaster" aria-live="polite" aria-relevant="additions">
      {toasts.map((t) => (
        <div
          key={t.id}
          className={`toast toast--${t.tone}`}
          role={t.tone === 'critical' || t.tone === 'error' ? 'alert' : 'status'}
        >
          <div className="toast__text">
            <strong>{t.title}</strong>
            {t.body && <span>{t.body}</span>}
          </div>
          {t.incidentId != null && (
            <button
              type="button"
              className="btn btn--small"
              onClick={() => {
                navigate(`/?incident=${t.incidentId}`);
                dismissToast(t.id);
              }}
            >
              Open
            </button>
          )}
          <button
            type="button"
            className="icon-btn"
            aria-label="Dismiss notification"
            onClick={() => dismissToast(t.id)}
          >
            ×
          </button>
        </div>
      ))}
    </div>
  );
}
