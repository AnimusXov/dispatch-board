package io.github.animusxov.dispatch.incident;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record CreateIncidentRequest(
        @NotNull IncidentType type,
        @NotNull Priority priority,
        @NotBlank @Size(min = 3, max = 200) String address,
        @Size(max = 2000) String description) {
}
