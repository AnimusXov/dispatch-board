package io.github.animusxov.dispatch.incident;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * Partial update: null fields are left unchanged. {@code version} is the version the client last
 * saw; if the incident has moved on since, the update is rejected with {@code STALE_VERSION}.
 * {@code type} and {@code address} are accepted in addition to the fields the contract lists.
 */
public record UpdateIncidentRequest(
        IncidentStatus status,
        Priority priority,
        IncidentType type,
        @Size(min = 3, max = 200) @Pattern(regexp = "(?s).*\\S.*", message = "must not be blank") String address,
        @Size(max = 2000) String description,
        @NotNull Long version) {
}
