package com.suaoficina.payable;

import com.suaoficina.user.User;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import java.time.LocalDate;

@RestController
@RequestMapping("/payables")
@RequiredArgsConstructor
@SecurityRequirement(name = "bearerAuth")
@PreAuthorize("hasRole('ADMIN')")
public class PayableController {
    private final PayableService service;

    @GetMapping
    public Page<PayableResponse> findAll(
            @RequestParam(required = false) PayableStatus status,
            @RequestParam(required = false) Boolean overdue,
            @RequestParam(required = false) Long supplierId,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate dueFrom,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate dueTo,
            @RequestParam(required = false) String search,
            @PageableDefault(size = 20, sort = "dueDate") Pageable pageable) {
        return service.findAll(status, overdue, supplierId, dueFrom, dueTo, search, pageable);
    }

    @GetMapping("/{id}")
    public PayableResponse findById(@PathVariable Long id) {
        return service.findById(id);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public PayableResponse create(@Valid @RequestBody PayableRequest request, @AuthenticationPrincipal User user) {
        return service.create(request, user);
    }

    @PutMapping("/{id}")
    public PayableResponse update(@PathVariable Long id, @Valid @RequestBody PayableRequest request) {
        return service.update(id, request);
    }

    @PostMapping("/{id}/pay")
    public PayableResponse pay(@PathVariable Long id, @Valid @RequestBody PayablePaymentRequest request) {
        return service.pay(id, request);
    }

    @PostMapping("/{id}/cancel")
    public PayableResponse cancel(@PathVariable Long id, @Valid @RequestBody(required = false) PayableCancellationRequest request) {
        return service.cancel(id, request);
    }

    @GetMapping("/summary")
    public PayableSummary summary() {
        return service.summary();
    }
}
