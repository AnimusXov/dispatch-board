package io.github.animusxov.dispatch.incident;

/**
 * Published inside the transaction with a snapshot taken after flush; broadcast as
 * {@code INCIDENT_CREATED} / {@code INCIDENT_UPDATED} only after commit.
 */
public record IncidentChangedEvent(long agencyId, Kind kind, IncidentDto incident) {

    public enum Kind {
        CREATED,
        UPDATED
    }
}
