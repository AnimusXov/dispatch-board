package io.github.animusxov.dispatch.realtime;

import io.github.animusxov.dispatch.incident.IncidentChangedEvent;
import io.github.animusxov.dispatch.unit.UnitChangedEvent;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * Bridges domain events to WebSocket clients. AFTER_COMMIT means a rolled-back change (stale
 * version, busy unit, ...) is never broadcast, and clients that refetch on a message always see
 * the committed state.
 */
@Component
public class RealtimeEventListener {

    private final RealtimePublisher publisher;

    public RealtimeEventListener(RealtimePublisher publisher) {
        this.publisher = publisher;
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onIncidentChanged(IncidentChangedEvent event) {
        RealtimeMessageType type = event.kind() == IncidentChangedEvent.Kind.CREATED
                ? RealtimeMessageType.INCIDENT_CREATED
                : RealtimeMessageType.INCIDENT_UPDATED;
        publisher.publish(event.agencyId(), type, event.incident());
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onUnitChanged(UnitChangedEvent event) {
        publisher.publish(event.agencyId(), RealtimeMessageType.UNIT_UPDATED, event.unit());
    }
}
