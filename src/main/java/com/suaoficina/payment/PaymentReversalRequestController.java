package com.suaoficina.payment;

import com.suaoficina.user.User;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequiredArgsConstructor
@RequestMapping("/payment-reversal-requests")
@SecurityRequirement(name = "bearerAuth")
@PreAuthorize("hasRole('ADMIN')")
public class PaymentReversalRequestController {

    private final PaymentService paymentService;

    @GetMapping
    public ResponseEntity<Page<PaymentReversalRequestResponse>> findAll(
            @RequestParam(required = false) PaymentReversalApprovalRequestStatus status,
            @PageableDefault(size = 20, sort = "requestedAt", direction = Sort.Direction.DESC) Pageable pageable) {
        return ResponseEntity.ok(paymentService.findReversalRequests(status, pageable));
    }

    @PostMapping("/{id}/approve")
    public ResponseEntity<PaymentReversalRequestResponse> approve(
            @PathVariable Long id, @AuthenticationPrincipal User currentUser) {
        return ResponseEntity.ok(paymentService.approveReversal(id, currentUser));
    }

    @PostMapping("/{id}/deny")
    public ResponseEntity<PaymentReversalRequestResponse> deny(
            @PathVariable Long id,
            @Valid @RequestBody(required = false) PaymentReversalDenialRequest request,
            @AuthenticationPrincipal User currentUser) {
        return ResponseEntity.ok(paymentService.denyReversal(id, request == null ? null : request.reason(), currentUser));
    }
}
