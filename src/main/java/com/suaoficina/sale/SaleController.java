package com.suaoficina.sale;

import com.suaoficina.auth.AdminOrOperator;
import com.suaoficina.user.User;
import com.suaoficina.user.Role;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import java.time.LocalDate;

@RestController
@RequestMapping("/sales")
@RequiredArgsConstructor
@SecurityRequirement(name = "bearerAuth")
public class SaleController {
    private final SaleService service;

    @PostMapping
    @AdminOrOperator
    public ResponseEntity<SaleResponse> create(@Valid @RequestBody SaleRequest request,
            @RequestHeader(value = "Idempotency-Key", required = false) String key,
            @AuthenticationPrincipal User user) {
        var result = service.create(request, user, key);
        return ResponseEntity.status(result.replay() ? HttpStatus.OK : HttpStatus.CREATED).body(result.sale());
    }

    @GetMapping("/{id}")
    @AdminOrOperator
    public SaleResponse findById(@PathVariable Long id, @AuthenticationPrincipal User user) {
        return service.findById(id, user.getRole() == Role.ADMIN);
    }

    @GetMapping
    @AdminOrOperator
    public Page<SaleResponse> findAll(@RequestParam(required = false) SaleStatus status,
            @RequestParam(required = false) Long clientId, @RequestParam(required = false) String search,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate createdFrom,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate createdTo,
            @PageableDefault(size = 20, sort = "createdAt", direction = Sort.Direction.DESC) Pageable pageable) {
        return service.findAll(status, clientId, search, createdFrom, createdTo, pageable);
    }

    @PostMapping("/{id}/cancel")
    @PreAuthorize("hasRole('ADMIN')")
    public SaleResponse cancel(@PathVariable Long id, @Valid @RequestBody SaleCancellationRequest request,
            @AuthenticationPrincipal User user) {
        return service.cancel(id, request, user);
    }
}
