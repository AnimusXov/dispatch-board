package io.github.animusxov.dispatch.unit;

import io.github.animusxov.dispatch.audit.AuditAction;
import io.github.animusxov.dispatch.audit.AuditEntityType;
import io.github.animusxov.dispatch.audit.AuditService;
import io.github.animusxov.dispatch.common.TimeSource;
import io.github.animusxov.dispatch.common.error.ApiException;
import io.github.animusxov.dispatch.incident.IncidentAssignment;
import io.github.animusxov.dispatch.incident.IncidentService;
import io.github.animusxov.dispatch.security.CurrentUser;
import java.time.Instant;
import java.util.List;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class UnitService {

    private final UnitRepository units;
    private final UnitViews views;
    private final IncidentService incidentService;
    private final AuditService audit;
    private final ApplicationEventPublisher events;
    private final TimeSource time;

    public UnitService(UnitRepository units, UnitViews views, IncidentService incidentService, AuditService audit,
                       ApplicationEventPublisher events, TimeSource time) {
        this.units = units;
        this.views = views;
        this.incidentService = incidentService;
        this.audit = audit;
        this.events = events;
        this.time = time;
    }

    @Transactional(readOnly = true)
    public List<UnitDto> list(CurrentUser user) {
        return views.forAgency(user.agencyId());
    }

    /**
     * Dispatchers and admins may change any unit of their agency; an officer only the unit they
     * crew. A unit from another agency is reported as not found before any permission check.
     */
    @Transactional
    public UnitDto changeStatus(CurrentUser user, long unitId, UnitStatus status) {
        Unit unit = units.findByIdAndAgencyId(unitId, user.agencyId())
                .orElseThrow(() -> ApiException.notFound("Unit", unitId));
        if (!user.canDispatch() && !user.crews(unitId)) {
            throw new AccessDeniedException("Officers may only change the status of their own unit");
        }
        UnitStatus previous = unit.getStatus();
        Instant now = time.now();
        if (!unit.changeStatus(status, now)) {
            return views.toDto(unit);
        }
        audit.record(user, AuditAction.UNIT_STATUS_CHANGED, AuditEntityType.UNIT, unitId, previous + "->" + status);
        IncidentAssignment assignment = incidentService.applyUnitStatus(user, unit, now);
        units.flush();
        UnitDto dto = views.toDto(unit, assignment);
        events.publishEvent(new UnitChangedEvent(user.agencyId(), dto));
        return dto;
    }
}
