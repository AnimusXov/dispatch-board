package io.github.animusxov.dispatch.incident;

import java.time.Instant;
import java.util.List;

public record IncidentDto(long id, String number, IncidentType type, Priority priority, IncidentStatus status,
                          String address, String description, Instant createdAt, Instant updatedAt,
                          String createdBy, long version, List<AssignedUnitDto> assignedUnits) {
}
