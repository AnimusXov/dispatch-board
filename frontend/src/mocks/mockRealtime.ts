import type { ConnectRealtime } from '../realtime/types';
import { bus, userFromToken } from './db';

/**
 * Stand-in for the STOMP connection when running against MSW: subscribes to
 * the in-memory bus and applies the same auth and agency checks the broker does.
 */
export const connectMockRealtime: ConnectRealtime = ({
  getToken,
  agencyId,
  onMessage,
  onStateChange,
}) => {
  onStateChange('connecting');
  const user = userFromToken(getToken());
  if (!user || user.agencyId !== agencyId) {
    console.warn('Mock broker rejected the connection');
    onStateChange('reconnecting');
    return () => {};
  }
  const timer = setTimeout(() => onStateChange('connected'), 150);
  const unsubscribe = bus.subscribe((targetAgency, message) => {
    if (targetAgency === agencyId) onMessage(message);
  });
  return () => {
    clearTimeout(timer);
    unsubscribe();
  };
};
