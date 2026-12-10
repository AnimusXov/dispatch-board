package io.github.animusxov.dispatch.unit;

import jakarta.validation.constraints.NotNull;

public record UpdateUnitStatusRequest(@NotNull UnitStatus status) {
}
