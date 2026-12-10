package io.github.animusxov.dispatch.notification;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.timeout;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import io.github.animusxov.dispatch.incident.Priority;
import io.github.animusxov.dispatch.realtime.RealtimeMessageType;
import io.github.animusxov.dispatch.realtime.RealtimePublisher;
import java.time.Instant;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import org.junit.jupiter.api.Test;

class InProcessNotificationDispatcherTest {

    private final NotificationService store = mock(NotificationService.class);
    private final RealtimePublisher realtime = mock(RealtimePublisher.class);
    private final InProcessNotificationDispatcher dispatcher = new InProcessNotificationDispatcher(store, realtime);

    @Test
    void worker_persistsInPriorityOrder_andBroadcastsAgencyWideOnly() {
        List<String> stored = new CopyOnWriteArrayList<>();
        when(store.store(any())).thenAnswer(inv -> {
            NotificationRequest r = inv.getArgument(0);
            stored.add(r.message());
            return new NotificationDto(stored.size(), r.priority(), r.message(), r.incidentId(), Instant.now(), false);
        });

        // Queued before the worker starts, so the order is decided by the queue alone.
        dispatcher.dispatch(NotificationRequest.forAgency(1, Priority.P3, "p3", 1L));
        dispatcher.dispatch(NotificationRequest.forUser(1, 7, Priority.P2, "p2-personal", 2L));
        dispatcher.dispatch(NotificationRequest.forAgency(1, Priority.P1, "p1", 3L));
        dispatcher.start();
        try {
            verify(store, timeout(2000).times(3)).store(any());
            assertThat(stored).containsExactly("p1", "p2-personal", "p3");
            verify(realtime, timeout(2000).times(2)).publish(eq(1L), eq(RealtimeMessageType.NOTIFICATION), any());
        } finally {
            dispatcher.stop();
        }
        assertThat(dispatcher.isRunning()).isFalse();
    }

    @Test
    void failedDeliveryIsLoggedAndDoesNotKillTheWorker() {
        when(store.store(any()))
                .thenThrow(new IllegalStateException("db down"))
                .thenReturn(new NotificationDto(2, Priority.P1, "ok", null, Instant.now(), false));
        dispatcher.start();
        try {
            dispatcher.dispatch(NotificationRequest.forAgency(1, Priority.P1, "boom", null));
            dispatcher.dispatch(NotificationRequest.forAgency(1, Priority.P1, "ok", null));
            verify(store, timeout(2000).times(2)).store(any());
            verify(realtime, timeout(2000).times(1)).publish(eq(1L), eq(RealtimeMessageType.NOTIFICATION), any());
        } finally {
            dispatcher.stop();
        }
    }

    @Test
    void personalNotificationIsNotBroadcast() {
        when(store.store(any())).thenReturn(new NotificationDto(1, Priority.P2, "x", null, Instant.now(), false));
        dispatcher.deliver(NotificationRequest.forUser(1, 5, Priority.P2, "x", null));
        verify(store, times(1)).store(any());
        verify(realtime, never()).publish(anyLong(), any(), any());
    }
}
