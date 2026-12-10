package io.github.animusxov.dispatch.notification;

/**
 * Delivery boundary for notifications. The in-process implementation queues in memory; a
 * distributed deployment would put SQS or Kafka behind this same interface (see README).
 */
public interface NotificationDispatcher {

    /** Accepts a notification for asynchronous delivery; never blocks the caller. */
    void dispatch(NotificationRequest request);
}
