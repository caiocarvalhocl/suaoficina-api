package com.suaoficina.payment;

import com.suaoficina.auth.AdminOrOperator;
import com.suaoficina.user.User;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.enums.ParameterIn;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import org.springframework.web.bind.annotation.RequestHeader;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequiredArgsConstructor
@RequestMapping("/service-orders/{orderId}/payments")
@SecurityRequirement(name = "bearerAuth")
@Tag(name = "Payments", description = "Payments of approved and completed service orders")
public class PaymentController {

    private final PaymentService paymentService;

    @GetMapping
    @AdminOrOperator
    @Operation(summary = "List the payments of a service order, including reversed ones")
    public ResponseEntity<List<PaymentResponse>> findByOrder(@PathVariable Long orderId) {
        return ResponseEntity.ok(paymentService.findByOrder(orderId));
    }

    @PostMapping
    @PreAuthorize("hasAnyRole('ADMIN', 'OPERADOR')")
    @Operation(summary = "Register a payment on an approved or completed service order")
    @ApiResponse(responseCode = "201", description = "Payment created")
    @ApiResponse(responseCode = "200", description = "Existing payment returned")
    @ApiResponse(responseCode = "409", description = "Idempotency key already used with different data")
    public ResponseEntity<PaymentResponse> register(
            @PathVariable Long orderId,
            @Valid @RequestBody PaymentRequest request,
            @Parameter(name = "Idempotency-Key", in = ParameterIn.HEADER, description = "Optional key scoped to the service order",
                    schema = @Schema(pattern = "[A-Za-z0-9_-]{1,64}", minLength = 1, maxLength = 64))
            @RequestHeader(value = "Idempotency-Key", required = false) String key,
            @AuthenticationPrincipal User currentUser) {
        PaymentRegistration result = paymentService.register(orderId, request, currentUser, key);
        return ResponseEntity.status(result.replay() ? HttpStatus.OK : HttpStatus.CREATED).body(result.payment());
    }

    @PostMapping("/{paymentId}/reversal")
    @PreAuthorize("hasAnyRole('ADMIN', 'OPERADOR')")
    @Operation(summary = "Reverse a payment registered by mistake",
            description = "The payment is kept, flagged as reversed, and stops counting as paid")
    public ResponseEntity<PaymentResponse> reverse(
            @PathVariable Long orderId,
            @PathVariable Long paymentId,
            @Valid @RequestBody PaymentReversalRequest request,
            @AuthenticationPrincipal User currentUser) {
        return ResponseEntity.ok(paymentService.reverse(orderId, paymentId, request, currentUser));
    }

    @PostMapping("/{paymentId}/reversal-requests")
    @AdminOrOperator
    public ResponseEntity<PaymentReversalRequestResponse> requestReversal(
            @PathVariable Long orderId,
            @PathVariable Long paymentId,
            @Valid @RequestBody PaymentReversalRequest request,
            @AuthenticationPrincipal User currentUser) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(paymentService.requestReversal(orderId, paymentId, request.reason(), currentUser));
    }

    @GetMapping("/reversal-requests")
    @AdminOrOperator
    public ResponseEntity<List<PaymentReversalRequestResponse>> findReversalRequests(@PathVariable Long orderId) {
        return ResponseEntity.ok(paymentService.findReversalRequests(orderId));
    }
}
