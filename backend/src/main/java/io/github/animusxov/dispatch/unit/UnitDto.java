package io.github.animusxov.dispatch.unit;

import java.time.Instant;

/** A unit as shown on the board; incident fields are null when the unit is not assigned. */
public record UnitDto(long id, String callSign, UnitStatus status, Long incidentId, String incidentNumber,
                      Instant updatedAt) {
}
