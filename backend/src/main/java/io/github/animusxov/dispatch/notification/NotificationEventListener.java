package io.github.animusxov.dispatch.notification;

import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

/** Hands notifications to the dispatcher only once the transaction that raised them has committed. */
@Component
public class NotificationEventListener {

    private final NotificationDispatcher dispatcher;

    public NotificationEventListener(NotificationDispatcher dispatcher) {
        this.dispatcher = dispatcher;
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void on(NotificationRequest request) {
        dispatcher.dispatch(request);
    }
}
