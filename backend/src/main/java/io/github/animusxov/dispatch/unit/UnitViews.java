package io.github.animusxov.dispatch.unit;

import io.github.animusxov.dispatch.incident.Incident;
import io.github.animusxov.dispatch.incident.IncidentAssignment;
import io.github.animusxov.dispatch.incident.IncidentAssignmentRepository;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.stereotype.Component;

/** Builds {@link UnitDto}s, which need the unit's current assignment (if any). */
@Component
public class UnitViews {

    private final UnitRepository units;
    private final IncidentAssignmentRepository assignments;

    public UnitViews(UnitRepository units, IncidentAssignmentRepository assignments) {
        this.units = units;
        this.assignments = assignments;
    }

    public UnitDto toDto(Unit unit, IncidentAssignment activeAssignment) {
        Incident incident = activeAssignment == null ? null : activeAssignment.getIncident();
        return new UnitDto(unit.getId(), unit.getCallSign(), unit.getStatus(),
                incident == null ? null : incident.getId(),
                incident == null ? null : incident.getNumber(),
                unit.getUpdatedAt());
    }

    public UnitDto toDto(Unit unit) {
        return toDto(unit, assignments.findActiveByUnitId(unit.getId()).orElse(null));
    }

    /** All units of an agency by call sign; two queries regardless of the number of units. */
    public List<UnitDto> forAgency(long agencyId) {
        Map<Long, IncidentAssignment> byUnit = assignments.findActiveByAgencyId(agencyId).stream()
                .collect(Collectors.toMap(a -> a.getUnit().getId(), Function.identity()));
        return units.findByAgencyIdOrderByCallSignAsc(agencyId).stream()
                .map(unit -> toDto(unit, byUnit.get(unit.getId())))
                .toList();
    }
}
