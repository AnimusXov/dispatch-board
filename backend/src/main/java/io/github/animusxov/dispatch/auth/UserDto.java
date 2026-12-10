package io.github.animusxov.dispatch.auth;

import io.github.animusxov.dispatch.user.Role;

/** The signed-in user. {@code unitId} is set for officers (the unit they may update), else null. */
public record UserDto(long id, String username, String displayName, Role role, long agencyId, String agencyName,
                      Long unitId) {
}
