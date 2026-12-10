package io.github.animusxov.dispatch.incident;

import java.util.Collection;
import java.util.Comparator;
import java.util.List;

final class IncidentMapper {

    private IncidentMapper() {
    }

    static IncidentDto toDto(Incident incident, Collection<IncidentAssignment> activeAssignments) {
        List<AssignedUnitDto> units = activeAssignments.stream()
                .sorted(Comparator.comparing(IncidentAssignment::getAssignedAt)
                        .thenComparing(IncidentAssignment::getId, Comparator.nullsLast(Comparator.naturalOrder())))
                .map(a -> new AssignedUnitDto(a.getUnit().getId(), a.getUnit().getCallSign(), a.getUnit().getStatus()))
                .toList();
        return new IncidentDto(
                incident.getId(),
                incident.getNumber(),
                incident.getType(),
                incident.getPriority(),
                incident.getStatus(),
                incident.getAddress(),
                incident.getDescription(),
                incident.getCreatedAt(),
                incident.getUpdatedAt(),
                incident.getCreatedBy().getUsername(),
                incident.getVersion(),
                units);
    }
}
