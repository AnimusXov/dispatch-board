import { useContext } from 'react';
import { ConnectionContext } from '../realtime/connectionContext';

const LABEL = {
  idle: 'Offline',
  connecting: 'Connecting…',
  connected: 'Live',
  reconnecting: 'Reconnecting…',
} as const;

export function ConnectionIndicator() {
  const state = useContext(ConnectionContext);
  return (
    <div
      className={`conn conn--${state}`}
      role="status"
      title={state === 'connected' ? 'Receiving live updates' : 'Live updates paused; retrying'}
    >
      <span className="conn__dot" aria-hidden="true" />
      <span>
        <span className="visually-hidden">Live updates: </span>
        {LABEL[state]}
      </span>
    </div>
  );
}
