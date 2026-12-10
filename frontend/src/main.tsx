import { StrictMode } from 'react';
import { createRoot } from 'react-dom/client';
import { BrowserRouter } from 'react-router';
import { App } from './App';
import { createQueryClient } from './queryClient';
import { connectStomp } from './realtime/stompRealtime';
import type { ConnectRealtime } from './realtime/types';
import './styles/app.css';

async function bootstrap() {
  let connectRealtime: ConnectRealtime = connectStomp;

  // `npm run dev:mock`: serve the API from Mock Service Worker. MODE is replaced
  // at build time, so none of this ends up in the production bundle.
  if (import.meta.env.MODE === 'mock') {
    const [{ worker, startSimulatedActivity }, { connectMockRealtime }] = await Promise.all([
      import('./mocks/browser'),
      import('./mocks/mockRealtime'),
    ]);
    try {
      await worker.start({ onUnhandledRequest: 'bypass', quiet: true });
    } catch (error) {
      console.error(error);
      document.getElementById('root')!.innerHTML =
        '<div class="splash" role="alert"><p>Mock mode needs Service Workers, which this browser ' +
        'blocked. Open the page in a regular Chrome, Edge or Firefox window, or run ' +
        '<code>npm run dev</code> against the back end.</p></div>';
      return;
    }
    startSimulatedActivity();
    connectRealtime = connectMockRealtime;
    console.info('Running against the in-browser mock API (MSW).');
  }

  createRoot(document.getElementById('root')!).render(
    <StrictMode>
      <BrowserRouter>
        <App queryClient={createQueryClient()} connectRealtime={connectRealtime} />
      </BrowserRouter>
    </StrictMode>,
  );
}

void bootstrap();
