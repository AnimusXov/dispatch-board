package io.github.animusxov.dispatch.user;

public enum Role {
    DISPATCHER,
    OFFICER,
    ADMIN;

    /** Dispatchers and admins run the board: create incidents, assign units, change any unit. */
    public boolean canDispatch() {
        return this == DISPATCHER || this == ADMIN;
    }
}
