package io.github.animusxov.dispatch.incident;

import io.github.animusxov.dispatch.audit.AuditAction;
import io.github.animusxov.dispatch.audit.AuditEntityType;
import io.github.animusxov.dispatch.audit.AuditEntryDto;
import io.github.animusxov.dispatch.audit.AuditService;
import io.github.animusxov.dispatch.common.TimeSource;
import io.github.animusxov.dispatch.common.error.ApiException;
import io.github.animusxov.dispatch.common.error.ErrorCode;
import io.github.animusxov.dispatch.common.pagination.KeysetCursor;
import io.github.animusxov.dispatch.common.pagination.PageResponse;
import io.github.animusxov.dispatch.common.pagination.PageSize;
import io.github.animusxov.dispatch.notification.NotificationRequest;
import io.github.animusxov.dispatch.security.CurrentUser;
import io.github.animusxov.dispatch.unit.Unit;
import io.github.animusxov.dispatch.unit.UnitChangedEvent;
import io.github.animusxov.dispatch.unit.UnitRepository;
import io.github.animusxov.dispatch.unit.UnitStatus;
import io.github.animusxov.dispatch.unit.UnitViews;
import io.github.animusxov.dispatch.user.AppUser;
import io.github.animusxov.dispatch.user.UserRepository;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Collectors;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Incident use cases. Every method is one transaction: the change, its audit entries and its
 * events either all happen or none do. Events are delivered to WebSocket clients and the
 * notification queue only after commit.
 *
 * <p>Concurrency: incidents and units carry a JPA {@code @Version}. Assigning or releasing a unit,
 * or a status change of an assigned unit, also bumps the incident's version, so e.g. "close" racing "assign" cannot leave a closed
 * incident with an active unit: one of the two transactions fails with {@code STALE_VERSION}.
 */
@Service
public class IncidentService {

    private final IncidentRepository incidents;
    private final IncidentAssignmentRepository assignments;
    private final UnitRepository units;
    private final UserRepository users;
    private final IncidentNumberGenerator numbers;
    private final AuditService audit;
    private final UnitViews unitViews;
    private final ApplicationEventPublisher events;
    private final TimeSource time;

    public IncidentService(IncidentRepository incidents, IncidentAssignmentRepository assignments,
                           UnitRepository units, UserRepository users, IncidentNumberGenerator numbers,
                           AuditService audit, UnitViews unitViews, ApplicationEventPublisher events,
                           TimeSource time) {
        this.incidents = incidents;
        this.assignments = assignments;
        this.units = units;
        this.users = users;
        this.numbers = numbers;
        this.audit = audit;
        this.unitViews = unitViews;
        this.events = events;
        this.time = time;
    }

    // ---------------------------------------------------------------- queries

    @Transactional(readOnly = true)
    public PageResponse<IncidentDto> list(CurrentUser user, IncidentFilter filter, String cursor, Integer size) {
        int pageSize = PageSize.clamp(size);
        KeysetCursor after = KeysetCursor.decode(cursor);
        // One extra row tells us whether there is a next page without a COUNT query.
        List<Incident> rows = incidents.search(user.agencyId(), filter, after, pageSize + 1);
        String next = null;
        if (rows.size() > pageSize) {
            rows = rows.subList(0, pageSize);
            Incident last = rows.get(pageSize - 1);
            next = new KeysetCursor(last.getCreatedAt(), last.getId()).encode();
        }
        return new PageResponse<>(toDtos(rows), next);
    }

    @Transactional(readOnly = true)
    public IncidentDto get(CurrentUser user, long id) {
        return toDto(load(user, id));
    }

    @Transactional(readOnly = true)
    public List<AuditEntryDto> auditTrail(CurrentUser user, long id) {
        if (!incidents.existsByIdAndAgencyId(id, user.agencyId())) {
            throw ApiException.notFound("Incident", id);
        }
        return audit.forEntity(user.agencyId(), AuditEntityType.INCIDENT, id);
    }

    // ---------------------------------------------------------------- commands

    @Transactional
    public IncidentDto create(CurrentUser user, CreateIncidentRequest request) {
        Instant now = time.now();
        AppUser creator = users.getReferenceById(user.id());
        Incident incident = new Incident(user.agencyId(), numbers.next(user.agencyId(), now), request.type(),
                request.priority(), request.address().strip(), normaliseDescription(request.description()),
                creator, now);
        incidents.saveAndFlush(incident);

        audit.record(user, AuditAction.INCIDENT_CREATED, AuditEntityType.INCIDENT, incident.getId(),
                "priority=" + incident.getPriority() + " type=" + incident.getType());

        IncidentDto dto = IncidentMapper.toDto(incident, List.of());
        events.publishEvent(new IncidentChangedEvent(user.agencyId(), IncidentChangedEvent.Kind.CREATED, dto));
        if (incident.getPriority().isUrgent()) {
            events.publishEvent(NotificationRequest.forAgency(user.agencyId(), incident.getPriority(),
                    summary(incident), incident.getId()));
        }
        return dto;
    }

    @Transactional
    public IncidentDto update(CurrentUser user, long id, UpdateIncidentRequest request) {
        Incident incident = load(user, id);
        if (incident.getVersion() != request.version()) {
            throw ApiException.staleVersion();
        }
        Instant now = time.now();

        List<String> changes = new ArrayList<>();
        if (request.priority() != null && request.priority() != incident.getPriority()) {
            changes.add("priority=" + incident.getPriority() + "->" + request.priority());
            incident.changePriority(request.priority(), now);
        }
        if (request.type() != null && request.type() != incident.getType()) {
            changes.add("type=" + incident.getType() + "->" + request.type());
            incident.changeType(request.type(), now);
        }
        if (request.address() != null && !request.address().strip().equals(incident.getAddress())) {
            changes.add("address changed");
            incident.changeAddress(request.address().strip(), now);
        }
        if (request.description() != null
                && !normaliseDescription(request.description()).equals(incident.getDescription())) {
            changes.add("description changed");
            incident.changeDescription(normaliseDescription(request.description()), now);
        }
        if (!changes.isEmpty()) {
            audit.record(user, AuditAction.INCIDENT_UPDATED, AuditEntityType.INCIDENT, id, String.join(" ", changes));
        }

        List<Unit> releasedUnits = List.of();
        if (request.status() != null) {
            IncidentStatus from = incident.getStatus();
            if (incident.changeStatus(request.status(), now)) {
                audit.record(user, AuditAction.STATUS_CHANGED, AuditEntityType.INCIDENT, id,
                        from + "->" + request.status());
                if (request.status() == IncidentStatus.CLOSED) {
                    releasedUnits = releaseAllUnits(user, incident, now);
                    events.publishEvent(NotificationRequest.forAgency(user.agencyId(), incident.getPriority(),
                            incident.getNumber() + " closed: " + summary(incident), id));
                }
                changes.add("status");
            }
        }

        if (changes.isEmpty()) {
            return toDto(incident);
        }
        incidents.flush();
        IncidentDto dto = toDto(incident);
        publishUpdated(user, dto);
        releasedUnits.forEach(unit -> publishUnit(user, unit, null));
        return dto;
    }

    @Transactional
    public IncidentDto assign(CurrentUser user, long incidentId, long unitId) {
        Incident incident = load(user, incidentId);
        Unit unit = units.findByIdAndAgencyId(unitId, user.agencyId())
                .orElseThrow(() -> ApiException.notFound("Unit", unitId));
        if (!incident.getStatus().isOpen()) {
            throw new ApiException(ErrorCode.INVALID_TRANSITION,
                    "Cannot assign a unit to closed incident " + incident.getNumber());
        }
        if (!unit.isAvailable()) {
            throw new ApiException(ErrorCode.UNIT_BUSY,
                    "Unit " + unit.getCallSign() + " is " + unit.getStatus() + ", not AVAILABLE");
        }
        Instant now = time.now();

        UnitStatus previous = unit.getStatus();
        unit.changeStatus(UnitStatus.EN_ROUTE, now);
        IncidentAssignment assignment = assignments.save(new IncidentAssignment(incident, unit, user.id(), now));
        incident.touch(now);
        audit.record(user, AuditAction.UNIT_ASSIGNED, AuditEntityType.INCIDENT, incidentId,
                "unit=" + unit.getCallSign());
        audit.record(user, AuditAction.UNIT_STATUS_CHANGED, AuditEntityType.UNIT, unitId,
                previous + "->" + UnitStatus.EN_ROUTE + " incident=" + incident.getNumber());

        if (incident.getStatus() == IncidentStatus.NEW) {
            incident.changeStatus(IncidentStatus.DISPATCHED, now);
            audit.record(user, AuditAction.STATUS_CHANGED, AuditEntityType.INCIDENT, incidentId,
                    IncidentStatus.NEW + "->" + IncidentStatus.DISPATCHED);
        }

        incidents.flush();
        IncidentDto dto = toDto(incident);
        publishUpdated(user, dto);
        publishUnit(user, unit, assignment);

        String message = unit.getCallSign() + " assigned to " + incident.getNumber() + ": " + summary(incident);
        for (AppUser officer : users.findByAgencyIdAndUnitId(user.agencyId(), unitId)) {
            events.publishEvent(NotificationRequest.forUser(user.agencyId(), officer.getId(),
                    incident.getPriority(), message, incidentId));
        }
        return dto;
    }

    @Transactional
    public IncidentDto unassign(CurrentUser user, long incidentId, long unitId) {
        Incident incident = load(user, incidentId);
        Unit unit = units.findByIdAndAgencyId(unitId, user.agencyId())
                .orElseThrow(() -> ApiException.notFound("Unit", unitId));
        IncidentAssignment assignment = assignments.findActiveByIncidentId(incidentId).stream()
                .filter(a -> a.getUnit().getId().equals(unitId))
                .findFirst()
                .orElseThrow(() -> new ApiException(ErrorCode.NOT_FOUND,
                        "Unit " + unit.getCallSign() + " is not assigned to " + incident.getNumber()));
        Instant now = time.now();
        release(user, incident, assignment, now, "unassigned");
        setAvailable(user, unit, now);

        incidents.flush();
        IncidentDto dto = toDto(incident);
        publishUpdated(user, dto);
        publishUnit(user, unit, null);
        return dto;
    }

    /**
     * Applies the incident side of a unit status change made through the units API: releasing the
     * assignment when the unit becomes free, and moving a {@code DISPATCHED} incident to
     * {@code ON_SCENE} when its unit arrives. Must run inside the caller's transaction.
     *
     * @return the unit's assignment after the change, or null if it has none
     */
    @Transactional(propagation = org.springframework.transaction.annotation.Propagation.MANDATORY)
    public IncidentAssignment applyUnitStatus(CurrentUser user, Unit unit, Instant now) {
        IncidentAssignment assignment = assignments.findActiveByUnitId(unit.getId()).orElse(null);
        if (assignment == null) {
            return null;
        }
        Incident incident = assignment.getIncident();
        IncidentAssignment result = assignment;
        if (unit.getStatus().releasesAssignment()) {
            release(user, incident, assignment, now, "unit set " + unit.getStatus());
            result = null;
        } else if (unit.getStatus() == UnitStatus.ON_SCENE && incident.getStatus() == IncidentStatus.DISPATCHED) {
            incident.changeStatus(IncidentStatus.ON_SCENE, now);
            audit.record(user, AuditAction.STATUS_CHANGED, AuditEntityType.INCIDENT, incident.getId(),
                    IncidentStatus.DISPATCHED + "->" + IncidentStatus.ON_SCENE + " (unit " + unit.getCallSign()
                            + " on scene)");
        } else {
            // The incident's view shows its units' statuses: treat this as a change to the incident.
            incident.touch(now);
        }
        incidents.flush();
        publishUpdated(user, toDto(incident));
        return result;
    }

    // ---------------------------------------------------------------- helpers

    private Incident load(CurrentUser user, long id) {
        return incidents.findByIdAndAgencyId(id, user.agencyId())
                .orElseThrow(() -> ApiException.notFound("Incident", id));
    }

    private List<Unit> releaseAllUnits(CurrentUser user, Incident incident, Instant now) {
        List<Unit> released = new ArrayList<>();
        for (IncidentAssignment assignment : assignments.findActiveByIncidentId(incident.getId())) {
            release(user, incident, assignment, now, "incident closed");
            setAvailable(user, assignment.getUnit(), now);
            released.add(assignment.getUnit());
        }
        return released;
    }

    private void release(CurrentUser user, Incident incident, IncidentAssignment assignment, Instant now,
                         String reason) {
        assignment.release(now);
        incident.touch(now);
        audit.record(user, AuditAction.UNIT_UNASSIGNED, AuditEntityType.INCIDENT, incident.getId(),
                "unit=" + assignment.getUnit().getCallSign() + " (" + reason + ")");
    }

    private void setAvailable(CurrentUser user, Unit unit, Instant now) {
        UnitStatus previous = unit.getStatus();
        if (unit.changeStatus(UnitStatus.AVAILABLE, now)) {
            audit.record(user, AuditAction.UNIT_STATUS_CHANGED, AuditEntityType.UNIT, unit.getId(),
                    previous + "->" + UnitStatus.AVAILABLE);
        }
    }

    private IncidentDto toDto(Incident incident) {
        return IncidentMapper.toDto(incident, assignments.findActiveByIncidentId(incident.getId()));
    }

    private List<IncidentDto> toDtos(List<Incident> rows) {
        if (rows.isEmpty()) {
            return List.of();
        }
        Map<Long, List<IncidentAssignment>> byIncident = assignments
                .findActiveByIncidentIds(rows.stream().map(Incident::getId).toList())
                .stream()
                .collect(Collectors.groupingBy(a -> a.getIncident().getId()));
        return rows.stream()
                .map(i -> IncidentMapper.toDto(i, byIncident.getOrDefault(i.getId(), List.of())))
                .toList();
    }

    private void publishUpdated(CurrentUser user, IncidentDto dto) {
        events.publishEvent(new IncidentChangedEvent(user.agencyId(), IncidentChangedEvent.Kind.UPDATED, dto));
    }

    private void publishUnit(CurrentUser user, Unit unit, IncidentAssignment activeAssignment) {
        events.publishEvent(new UnitChangedEvent(user.agencyId(), unitViews.toDto(unit, activeAssignment)));
    }

    private static String summary(Incident incident) {
        return incident.getPriority() + " " + incident.getType() + " at " + incident.getAddress();
    }

    private static String normaliseDescription(String description) {
        return Objects.requireNonNullElse(description, "").strip();
    }
}
