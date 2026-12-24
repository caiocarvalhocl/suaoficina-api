package com.suaoficina.workshop;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/workshop")
@RequiredArgsConstructor
@SecurityRequirement(name = "bearerAuth")
@Tag(name = "Workshop", description = "Workshop settings for printed documents")
public class WorkshopController {

    private final WorkshopService workshopService;

    @GetMapping
    @Operation(summary = "Get workshop settings", description = "Returns null fields when the workshop is not configured")
    public ResponseEntity<WorkshopResponse> find() {
        return ResponseEntity.ok(workshopService.find());
    }

    @PutMapping
    @PreAuthorize("hasRole('ADMIN')")
    @Operation(summary = "Save workshop settings", description = "Creates or replaces the singleton settings (ADMIN only)")
    public ResponseEntity<WorkshopResponse> update(@Valid @RequestBody WorkshopRequest request) {
        return ResponseEntity.ok(workshopService.update(request));
    }
}
