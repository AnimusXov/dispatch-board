import { useMutation, useQueryClient } from '@tanstack/react-query';
import { useCallback, useId, useRef, useState } from 'react';
import { useNavigate } from 'react-router';
import { notificationsApi } from '../../api/endpoints';
import { describeError } from '../../api/errorMessages';
import { queryKeys } from '../../api/queryKeys';
import type { Notification } from '../../api/types';
import { PriorityBadge } from '../../components/Chips';
import { showToast } from '../../components/toastStore';
import { formatTime } from '../../domain/format';
import { useDismiss } from '../../hooks/useDismiss';
import { useNotifications } from '../queries';

export function NotificationBell() {
  const [open, setOpen] = useState(false);
  const wrapperRef = useRef<HTMLDivElement>(null);
  const buttonRef = useRef<HTMLButtonElement>(null);
  const panelId = useId();
  const navigate = useNavigate();
  const queryClient = useQueryClient();
  const { data: notifications = [], isError } = useNotifications();
  const unread = notifications.filter((n) => !n.read);

  const onDismiss = useCallback((reason: 'escape' | 'outside') => {
    setOpen(false);
    if (reason === 'escape') buttonRef.current?.focus();
  }, []);
  useDismiss(wrapperRef, open, onDismiss);

  const markRead = useMutation({
    mutationFn: (ids: number[]) => Promise.all(ids.map((id) => notificationsApi.markRead(id))),
    onMutate: (ids) => {
      // Optimistic: the badge drops immediately; rolled back on failure.
      const previous = queryClient.getQueryData<Notification[]>(queryKeys.notifications);
      queryClient.setQueryData<Notification[]>(queryKeys.notifications, (old) =>
        old?.map((n) => (ids.includes(n.id) ? { ...n, read: true } : n)),
      );
      return { previous };
    },
    onError: (error, _ids, context) => {
      queryClient.setQueryData(queryKeys.notifications, context?.previous);
      showToast({ tone: 'error', title: 'Could not mark as read', body: describeError(error) });
    },
  });

  return (
    <div className="bell" ref={wrapperRef}>
      <button
        ref={buttonRef}
        type="button"
        className="icon-btn bell__button"
        aria-label={`Notifications, ${unread.length} unread`}
        aria-expanded={open}
        aria-controls={open ? panelId : undefined}
        onClick={() => setOpen((o) => !o)}
      >
        <svg viewBox="0 0 24 24" width="20" height="20" aria-hidden="true">
          <path
            fill="currentColor"
            d="M12 22a2.5 2.5 0 0 0 2.45-2h-4.9A2.5 2.5 0 0 0 12 22Zm7-6V11a7 7 0 0 0-5.5-6.84V3a1.5 1.5 0 0 0-3 0v1.16A7 7 0 0 0 5 11v5l-2 2v1h18v-1Z"
          />
        </svg>
        {unread.length > 0 && (
          <span className="bell__badge" aria-hidden="true">
            {unread.length > 99 ? '99+' : unread.length}
          </span>
        )}
      </button>
      {open && (
        <div id={panelId} className="bell__panel" role="region" aria-label="Notifications">
          <div className="bell__header">
            <h2>Notifications</h2>
            <button
              type="button"
              className="btn btn--small"
              disabled={unread.length === 0 || markRead.isPending}
              onClick={() => markRead.mutate(unread.map((n) => n.id))}
            >
              Mark all read
            </button>
          </div>
          {isError && <p className="muted bell__empty">Could not load notifications.</p>}
          {!isError && notifications.length === 0 && (
            <p className="muted bell__empty">No notifications.</p>
          )}
          <ul className="bell__list">
            {notifications.map((n) => (
              <li key={n.id} className={`bell__item ${n.read ? '' : 'bell__item--unread'}`}>
                <PriorityBadge priority={n.priority} />
                <div className="bell__body">
                  {n.incidentId != null ? (
                    <button
                      type="button"
                      className="link-btn"
                      onClick={() => {
                        setOpen(false);
                        if (!n.read) markRead.mutate([n.id]);
                        navigate(`/?incident=${n.incidentId}`);
                      }}
                    >
                      {n.message}
                    </button>
                  ) : (
                    <span>{n.message}</span>
                  )}
                  <time className="muted" dateTime={n.createdAt}>
                    {formatTime(n.createdAt)}
                  </time>
                </div>
                {!n.read && (
                  <button
                    type="button"
                    className="btn btn--small"
                    aria-label={`Mark read: ${n.message}`}
                    onClick={() => markRead.mutate([n.id])}
                  >
                    Mark read
                  </button>
                )}
              </li>
            ))}
          </ul>
        </div>
      )}
    </div>
  );
}
