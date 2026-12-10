package io.github.animusxov.dispatch.unit;

public enum UnitStatus {
    AVAILABLE,
    EN_ROUTE,
    ON_SCENE,
    OUT_OF_SERVICE;

    /** Statuses that end a unit's involvement in its incident (the assignment is released). */
    public boolean releasesAssignment() {
        return this == AVAILABLE || this == OUT_OF_SERVICE;
    }
}
