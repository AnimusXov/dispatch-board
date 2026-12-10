package io.github.animusxov.dispatch.notification;

import io.github.animusxov.dispatch.realtime.RealtimeMessageType;
import io.github.animusxov.dispatch.realtime.RealtimePublisher;
import java.util.List;
import java.util.concurrent.TimeUnit;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.SmartLifecycle;
import org.springframework.stereotype.Component;

/**
 * Single-JVM {@link NotificationDispatcher}: a priority queue drained by one worker thread, which
 * persists each notification and then pushes it to the agency's WebSocket topic.
 *
 * <p>Trade-off: the queue lives in memory, so notifications accepted but not yet delivered are lost
 * if the process dies. That is acceptable for a demo board (the incident itself is committed and
 * broadcast regardless); a production setup would use a transactional outbox plus SQS/Kafka.
 */
@Component
public class InProcessNotificationDispatcher implements NotificationDispatcher, SmartLifecycle {

    private static final Logger log = LoggerFactory.getLogger(InProcessNotificationDispatcher.class);

    private final NotificationQueue queue = new NotificationQueue();
    private final NotificationService notifications;
    private final RealtimePublisher realtime;

    private volatile boolean running;
    private Thread worker;

    public InProcessNotificationDispatcher(NotificationService notifications, RealtimePublisher realtime) {
        this.notifications = notifications;
        this.realtime = realtime;
    }

    @Override
    public void dispatch(NotificationRequest request) {
        queue.offer(request);
    }

    @Override
    public synchronized void start() {
        if (running) {
            return;
        }
        running = true;
        worker = new Thread(this::runLoop, "notification-dispatcher");
        worker.setDaemon(true);
        worker.start();
    }

    @Override
    public synchronized void stop() {
        running = false;
        if (worker != null) {
            worker.interrupt();
            try {
                worker.join(TimeUnit.SECONDS.toMillis(5));
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
            worker = null;
        }
        List<NotificationRequest> undelivered = queue.drain();
        if (!undelivered.isEmpty()) {
            log.warn("Shutting down with {} undelivered notifications", undelivered.size());
        }
    }

    @Override
    public boolean isRunning() {
        return running;
    }

    /** Pending deliveries; exposed for monitoring and tests. */
    public int pending() {
        return queue.size();
    }

    private void runLoop() {
        while (running) {
            NotificationRequest request;
            try {
                request = queue.take();
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return;
            }
            deliver(request);
        }
    }

    void deliver(NotificationRequest request) {
        try {
            NotificationDto stored = notifications.store(request);
            // Only agency-wide notifications go to the shared topic; personal ones (e.g. "your unit
            // was assigned") are fetched by their recipient via GET /api/notifications.
            if (request.recipientUserId() == null) {
                realtime.publish(request.agencyId(), RealtimeMessageType.NOTIFICATION, stored);
            }
        } catch (RuntimeException e) {
            log.error("Failed to deliver notification {} for agency {}", request.message(), request.agencyId(), e);
        }
    }
}
