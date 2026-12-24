package com.suaoficina.vehicle;

import com.suaoficina.user.Role;
import com.suaoficina.user.User;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/vehicles/revision-due")
@RequiredArgsConstructor
@SecurityRequirement(name = "bearerAuth")
@Tag(name = "Vehicles", description = "Vehicle management")
public class VehicleRevisionController {

    private final VehicleRevisionService vehicleRevisionService;

    @GetMapping
    @Operation(summary = "List vehicles due for revision",
            description = "Active vehicles of active clients whose last completed service order is older than the configured months or whose mileage grew past the configured kilometers. Ordered by the oldest last service first; the sort parameter is ignored")
    public ResponseEntity<Page<VehicleRevisionResponse>> findDueForRevision(
            @PageableDefault(size = 20) Pageable pageable,
            @AuthenticationPrincipal User currentUser) {
        return ResponseEntity.ok(vehicleRevisionService.findDueForRevision(pageable,
                currentUser.getRole() != Role.MECANICO));
    }
}
