package io.github.animusxov.dispatch.incident;

import jakarta.validation.constraints.NotNull;

public record AssignUnitRequest(@NotNull Long unitId) {
}
