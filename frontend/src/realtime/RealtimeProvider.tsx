import { useQueryClient } from '@tanstack/react-query';
import { useEffect, useState, type ReactNode } from 'react';
import { tokenStore } from '../auth/tokenStore';
import { useAuth } from '../auth/useAuth';
import { showToast } from '../components/toastStore';
import { ConnectionContext } from './connectionContext';
import { applyLiveMessage } from './cacheUpdates';
import { highlightIncident } from './highlights';
import type { ConnectRealtime, ConnectionState } from './types';

/**
 * Owns the live connection for the signed-in user and routes every message
 * into the query cache. Components never talk to the socket directly.
 */
export function RealtimeProvider({
  connect,
  children,
}: {
  connect: ConnectRealtime;
  children: ReactNode;
}) {
  const queryClient = useQueryClient();
  const { user } = useAuth();
  const agencyId = user?.agencyId;
  const [state, setState] = useState<ConnectionState>('idle');

  useEffect(() => {
    if (agencyId === undefined) return;
    const disconnect = connect({
      getToken: tokenStore.get,
      agencyId,
      onStateChange: setState,
      onResync: () => {
        void queryClient.invalidateQueries();
      },
      onMessage: (message) =>
        applyLiveMessage(queryClient, message, {
          onIncidentCreated: (incident) => highlightIncident(incident.id),
          onNotification: (n) => {
            if (n.priority === 'P1') {
              showToast({
                tone: 'critical',
                title: 'P1 alert',
                body: n.message,
                incidentId: n.incidentId,
              });
            }
          },
        }),
    });
    return () => {
      disconnect();
      setState('idle');
    };
  }, [agencyId, connect, queryClient]);

  return <ConnectionContext.Provider value={state}>{children}</ConnectionContext.Provider>;
}
