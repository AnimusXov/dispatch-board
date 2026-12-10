package io.github.animusxov.dispatch.incident;

/** Incident urgency; P1 is the most urgent. Declaration order is urgency order. */
public enum Priority {
    P1,
    P2,
    P3,
    P4;

    /** P1 and P2 incidents notify the whole agency when created. */
    public boolean isUrgent() {
        return this == P1 || this == P2;
    }
}
