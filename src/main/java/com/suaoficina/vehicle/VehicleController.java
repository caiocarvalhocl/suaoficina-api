package com.suaoficina.vehicle;

import com.suaoficina.shared.RecordDeletionService;
import com.suaoficina.exception.GlobalExceptionHandler.ErrorResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import com.suaoficina.auth.AdminOrOperator;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import java.time.LocalDate;
import java.util.List;

@RestController
@RequestMapping("/vehicles")
@RequiredArgsConstructor
@SecurityRequirement(name = "bearerAuth")
@Tag(name = "Vehicles", description = "Vehicle management")
public class VehicleController {
    private final VehicleService vehicleService;
    private final RecordDeletionService recordDeletionService;

    @GetMapping
    @Operation(summary = "List vehicles",
            description = "clientId keeps the vehicles of that owner; brand and model match part of the text "
                    + "ignoring case; year matches exactly; createdFrom and createdTo (yyyy-MM-dd, inclusive) "
                    + "filter by registration date; sort accepts id, licensePlate, brand, model, year, color, "
                    + "currentMileage, active, createdAt and client.name")
    public ResponseEntity<Page<VehicleResponse>> findAll(
            @RequestParam(required = false) String search,
            @RequestParam(required = false) Boolean active,
            @RequestParam(required = false) Long clientId,
            @RequestParam(required = false) String brand,
            @RequestParam(required = false) String model,
            @RequestParam(required = false) String year,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate createdFrom,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate createdTo,
            @PageableDefault(size = 20, sort = "licensePlate", direction = Sort.Direction.ASC) Pageable pageable) {
        VehicleFilter filter = new VehicleFilter(search, active, clientId, brand, model, year, createdFrom,
                createdTo);
        return ResponseEntity.ok(vehicleService.findAll(filter, pageable));
    }

    @GetMapping("/{id}")
    @Operation(summary = "Find vehicle by ID")
    public ResponseEntity<VehicleResponse> findById(@PathVariable Long id) {
        return ResponseEntity.ok(vehicleService.findById(id));
    }

    @GetMapping("/license-plate/{licensePlate}")
    @Operation(summary = "Find vehicle by license plate")
    public ResponseEntity<VehicleResponse> findByLicensePlate(@PathVariable String licensePlate) {
        return ResponseEntity.ok(vehicleService.findByLicensePlate(licensePlate));
    }

    @GetMapping("/client/{clientId}")
    @AdminOrOperator
    @Operation(summary = "List vehicles by client")
    public ResponseEntity<List<VehicleResponse>> findByClient(@PathVariable Long clientId,
            @RequestParam(defaultValue = "false") boolean includeInactive) {
        return ResponseEntity.ok(vehicleService.findByClient(clientId, includeInactive));
    }

    @GetMapping("/count")
    @Operation(summary = "Count vehicles")
    public ResponseEntity<Long> count() {
        long count = vehicleService.countVehicles();
        return ResponseEntity.ok(count);
    }

    @PostMapping
    @AdminOrOperator
    @Operation(summary = "Create vehicle")
    public ResponseEntity<VehicleResponse> create(@Valid @RequestBody VehicleRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(vehicleService.create(request));
    }

    @PutMapping("/{id}")
    @AdminOrOperator
    @Operation(summary = "Update vehicle")
    public ResponseEntity<VehicleResponse> update(@PathVariable Long id, @Valid @RequestBody VehicleRequest request) {
        return ResponseEntity.ok(vehicleService.update(id, request));
    }

    @PatchMapping("/{id}/toggle-status")
    @AdminOrOperator
    @Operation(summary = "Toggle vehicle active status")
    public ResponseEntity<VehicleResponse> toggleStatus(@PathVariable Long id) {
        return ResponseEntity.ok(vehicleService.toggleStatus(id));
    }

    @DeleteMapping("/{id}")
    @AdminOrOperator
    @Operation(summary = "Delete vehicle")
    @ApiResponse(responseCode = "204", description = "Vehicle deleted")
    @ApiResponse(responseCode = "404", description = "Vehicle not found", content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(responseCode = "409", description = "Deletion blocked", content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    public ResponseEntity<Void> delete(@PathVariable Long id) {
        recordDeletionService.deleteVehicle(id);
        return ResponseEntity.noContent().build();
    }
}
