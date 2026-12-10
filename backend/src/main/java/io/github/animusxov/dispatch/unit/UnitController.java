package io.github.animusxov.dispatch.unit;

import io.github.animusxov.dispatch.security.CurrentUser;
import io.swagger.v3.oas.annotations.Operation;
import jakarta.validation.Valid;
import java.util.List;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/units")
public class UnitController {

    private final UnitService unitService;

    public UnitController(UnitService unitService) {
        this.unitService = unitService;
    }

    @Operation(summary = "Units of the caller's agency, by call sign")
    @GetMapping
    public List<UnitDto> list(@AuthenticationPrincipal CurrentUser user) {
        return unitService.list(user);
    }

    @Operation(summary = "Change a unit's status (officers: own unit only)")
    @PatchMapping("/{id}/status")
    public UnitDto changeStatus(@AuthenticationPrincipal CurrentUser user, @PathVariable long id,
                                @Valid @RequestBody UpdateUnitStatusRequest request) {
        return unitService.changeStatus(user, id, request.status());
    }
}
