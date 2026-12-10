import { Client, ReconnectionTimeMode } from '@stomp/stompjs';
import { liveMessageSchema } from '../api/types';
import type { ConnectRealtime } from './types';

export function brokerUrl(location: Pick<Location, 'protocol' | 'host'> = window.location): string {
  return `${location.protocol === 'https:' ? 'wss' : 'ws'}://${location.host}/ws`;
}

/**
 * STOMP 1.2 over a native WebSocket (no SockJS). Reconnects with exponential
 * backoff (1 s doubling up to 30 s) and asks the app to resync afterwards,
 * because messages published while we were offline are lost.
 */
export const connectStomp: ConnectRealtime = ({
  getToken,
  agencyId,
  onMessage,
  onStateChange,
  onResync,
}) => {
  let hasConnected = false;

  const client = new Client({
    brokerURL: brokerUrl(),
    reconnectDelay: 1_000,
    maxReconnectDelay: 30_000,
    reconnectTimeMode: ReconnectionTimeMode.EXPONENTIAL,
    heartbeatIncoming: 10_000,
    heartbeatOutgoing: 10_000,
    beforeConnect: (c) => {
      onStateChange(hasConnected ? 'reconnecting' : 'connecting');
      const token = getToken();
      c.connectHeaders = token ? { Authorization: `Bearer ${token}` } : {};
    },
    onConnect: () => {
      client.subscribe(`/topic/agency.${agencyId}`, (frame) => {
        let json: unknown;
        try {
          json = JSON.parse(frame.body);
        } catch {
          console.warn('Ignoring non-JSON live message');
          return;
        }
        const parsed = liveMessageSchema.safeParse(json);
        if (parsed.success) onMessage(parsed.data);
        else console.warn('Ignoring unexpected live message', parsed.error);
      });
      onStateChange('connected');
      if (hasConnected) onResync();
      hasConnected = true;
    },
    onWebSocketClose: () => {
      if (client.active) onStateChange('reconnecting');
    },
    onStompError: (frame) => {
      console.warn('STOMP error:', frame.headers.message ?? frame.body);
    },
  });

  client.activate();
  return () => {
    void client.deactivate();
  };
};
