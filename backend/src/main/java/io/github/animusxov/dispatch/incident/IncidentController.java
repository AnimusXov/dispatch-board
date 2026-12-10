package io.github.animusxov.dispatch.incident;

import io.github.animusxov.dispatch.audit.AuditEntryDto;
import io.github.animusxov.dispatch.common.pagination.PageResponse;
import io.github.animusxov.dispatch.security.CurrentUser;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import jakarta.validation.Valid;
import java.net.URI;
import java.util.List;
import java.util.Set;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;

@RestController
@RequestMapping("/api/incidents")
public class IncidentController {

    private static final String DISPATCH_ROLES = "hasAnyRole('DISPATCHER', 'ADMIN')";

    private final IncidentService incidentService;

    public IncidentController(IncidentService incidentService) {
        this.incidentService = incidentService;
    }

    @Operation(summary = "List incidents, newest first, keyset-paginated")
    @GetMapping
    public PageResponse<IncidentDto> list(
            @AuthenticationPrincipal CurrentUser user,
            @Parameter(description = "Comma-separated statuses") @RequestParam(required = false) Set<IncidentStatus> status,
            @Parameter(description = "Comma-separated priorities") @RequestParam(required = false) Set<Priority> priority,
            @Parameter(description = "Comma-separated types") @RequestParam(required = false) Set<IncidentType> type,
            @Parameter(description = "Case-insensitive text in address or description") @RequestParam(required = false) String q,
            @Parameter(description = "Opaque cursor from the previous page") @RequestParam(required = false) String cursor,
            @Parameter(description = "Page size, default 50, max 200") @RequestParam(required = false) Integer size) {
        return incidentService.list(user, new IncidentFilter(status, priority, type, q), cursor, size);
    }

    @GetMapping("/{id}")
    public IncidentDto get(@AuthenticationPrincipal CurrentUser user, @PathVariable long id) {
        return incidentService.get(user, id);
    }

    @Operation(summary = "Create an incident (DISPATCHER, ADMIN)")
    @PreAuthorize(DISPATCH_ROLES)
    @PostMapping
    public ResponseEntity<IncidentDto> create(@AuthenticationPrincipal CurrentUser user,
                                              @Valid @RequestBody CreateIncidentRequest request) {
        IncidentDto created = incidentService.create(user, request);
        URI location = ServletUriComponentsBuilder.fromCurrentRequest()
                .path("/{id}")
                .buildAndExpand(created.id())
                .toUri();
        return ResponseEntity.created(location).body(created);
    }

    @Operation(summary = "Update status, priority or details (DISPATCHER, ADMIN); requires the current version")
    @PreAuthorize(DISPATCH_ROLES)
    @PatchMapping("/{id}")
    public IncidentDto update(@AuthenticationPrincipal CurrentUser user, @PathVariable long id,
                              @Valid @RequestBody UpdateIncidentRequest request) {
        return incidentService.update(user, id, request);
    }

    @Operation(summary = "Assign an available unit (DISPATCHER, ADMIN)")
    @PreAuthorize(DISPATCH_ROLES)
    @PostMapping("/{id}/assignments")
    public IncidentDto assign(@AuthenticationPrincipal CurrentUser user, @PathVariable long id,
                              @Valid @RequestBody AssignUnitRequest request) {
        return incidentService.assign(user, id, request.unitId());
    }

    @Operation(summary = "Release a unit from the incident (DISPATCHER, ADMIN)")
    @PreAuthorize(DISPATCH_ROLES)
    @DeleteMapping("/{id}/assignments/{unitId}")
    public IncidentDto unassign(@AuthenticationPrincipal CurrentUser user, @PathVariable long id,
                                @PathVariable long unitId) {
        return incidentService.unassign(user, id, unitId);
    }

    @Operation(summary = "Audit trail of one incident, oldest first")
    @GetMapping("/{id}/audit")
    public List<AuditEntryDto> audit(@AuthenticationPrincipal CurrentUser user, @PathVariable long id) {
        return incidentService.auditTrail(user, id);
    }
}
