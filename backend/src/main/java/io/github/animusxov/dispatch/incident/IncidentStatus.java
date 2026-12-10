package io.github.animusxov.dispatch.incident;

import java.util.Collections;
import java.util.EnumSet;
import java.util.Map;
import java.util.Set;

/**
 * Incident lifecycle. The allowed moves are
 * {@code NEW -> DISPATCHED -> ON_SCENE -> CLOSED}, plus closing straight from
 * {@code NEW} or {@code DISPATCHED} (e.g. a cancelled call). {@code CLOSED} is final.
 */
public enum IncidentStatus {
    NEW,
    DISPATCHED,
    ON_SCENE,
    CLOSED;

    private static final Map<IncidentStatus, Set<IncidentStatus>> ALLOWED = Map.of(
            NEW, EnumSet.of(DISPATCHED, CLOSED),
            DISPATCHED, EnumSet.of(ON_SCENE, CLOSED),
            ON_SCENE, EnumSet.of(CLOSED),
            CLOSED, EnumSet.noneOf(IncidentStatus.class));

    public boolean canTransitionTo(IncidentStatus target) {
        return ALLOWED.get(this).contains(target);
    }

    public Set<IncidentStatus> allowedTargets() {
        return Collections.unmodifiableSet(ALLOWED.get(this));
    }

    public boolean isOpen() {
        return this != CLOSED;
    }
}
