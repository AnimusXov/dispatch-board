import type { LiveMessage } from '../api/types';

export type ConnectionState = 'idle' | 'connecting' | 'connected' | 'reconnecting';

export interface RealtimeOptions {
  /** Read lazily so a reconnect always uses the current token. */
  getToken: () => string | null;
  agencyId: number;
  onMessage: (message: LiveMessage) => void;
  onStateChange: (state: ConnectionState) => void;
  /** Called after a reconnect: messages may have been missed while offline. */
  onResync: () => void;
}

/** Opens a live connection and returns a function that closes it. */
export type ConnectRealtime = (options: RealtimeOptions) => () => void;
