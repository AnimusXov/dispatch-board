package io.github.animusxov.dispatch.audit;

import io.github.animusxov.dispatch.common.pagination.PageResponse;
import io.github.animusxov.dispatch.security.CurrentUser;
import io.swagger.v3.oas.annotations.Operation;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/audit")
public class AuditController {

    private final AuditService auditService;

    public AuditController(AuditService auditService) {
        this.auditService = auditService;
    }

    @Operation(summary = "Agency-wide audit log, newest first (ADMIN)")
    @PreAuthorize("hasRole('ADMIN')")
    @GetMapping
    public PageResponse<AuditEntryDto> list(@AuthenticationPrincipal CurrentUser user,
                                            @RequestParam(required = false) String cursor,
                                            @RequestParam(required = false) Integer size) {
        return auditService.agencyLog(user, cursor, size);
    }
}
