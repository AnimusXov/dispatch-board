package io.github.animusxov.dispatch.incident;

import io.github.animusxov.dispatch.unit.UnitStatus;

public record AssignedUnitDto(long unitId, String callSign, UnitStatus status) {
}
