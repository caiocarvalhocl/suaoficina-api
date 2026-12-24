package com.suaoficina.servicecatalog;

import com.suaoficina.auth.AdminOrOperator;
import com.suaoficina.user.Role;
import com.suaoficina.user.User;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/service-catalog")
@RequiredArgsConstructor
@SecurityRequirement(name = "bearerAuth")
public class ServiceCatalogItemController {
    private final ServiceCatalogItemService service;

    @GetMapping
    public ResponseEntity<Page<ServiceCatalogItemResponse>> findAll(
            @RequestParam(required = false) String search,
            @RequestParam(required = false) Boolean active,
            @PageableDefault(size = 20, sort = "name") Pageable pageable, @AuthenticationPrincipal User user) {
        return ResponseEntity.ok(service.findAll(search, active, pageable, user.getRole() == Role.MECANICO));
    }

    @GetMapping("/{id}")
    public ResponseEntity<ServiceCatalogItemResponse> findById(@PathVariable Long id, @AuthenticationPrincipal User user) {
        return ResponseEntity.ok(service.findById(id, user.getRole() == Role.MECANICO));
    }

    @PostMapping
    @AdminOrOperator
    public ResponseEntity<ServiceCatalogItemResponse> create(@Valid @RequestBody ServiceCatalogItemRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(service.create(request));
    }

    @PutMapping("/{id}")
    @AdminOrOperator
    public ResponseEntity<ServiceCatalogItemResponse> update(@PathVariable Long id, @Valid @RequestBody ServiceCatalogItemRequest request) {
        return ResponseEntity.ok(service.update(id, request));
    }

    @PatchMapping("/{id}/toggle-status")
    @AdminOrOperator
    public ResponseEntity<ServiceCatalogItemResponse> toggleStatus(@PathVariable Long id) {
        return ResponseEntity.ok(service.toggleStatus(id));
    }
}
