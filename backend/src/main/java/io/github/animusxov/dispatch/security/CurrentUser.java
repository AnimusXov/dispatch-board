package io.github.animusxov.dispatch.security;

import io.github.animusxov.dispatch.user.Role;

/**
 * The authenticated caller, rebuilt from the JWT on every request. {@code agencyId} is the
 * tenant every query is scoped to; it never comes from request parameters.
 */
public record CurrentUser(long id, String username, long agencyId, Role role, Long unitId) {

    public boolean canDispatch() {
        return role.canDispatch();
    }

    public boolean crews(long unitId) {
        return this.unitId != null && this.unitId == unitId;
    }
}
