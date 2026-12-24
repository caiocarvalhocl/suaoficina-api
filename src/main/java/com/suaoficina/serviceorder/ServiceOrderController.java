package com.suaoficina.serviceorder;

import com.suaoficina.auth.AdminOrOperator;
import com.suaoficina.exception.BusinessException;
import com.suaoficina.payment.PaymentStatus;
import com.suaoficina.user.User;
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
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Map;

@RestController
@RequiredArgsConstructor
@RequestMapping("/service-orders")
@SecurityRequirement(name = "bearerAuth")
@Tag(name = "Service Orders", description = "Service order management")
public class ServiceOrderController {

    private final ServiceOrderService serviceOrderService;
    private final OrderNotificationService notifications;

    @PostMapping("/{id}/notifications/resend")
    @AdminOrOperator
    public ResponseEntity<Void> resendNotification(@PathVariable Long id) {
        notifications.resend(id);
        return ResponseEntity.accepted().build();
    }

    @GetMapping
    @Operation(summary = "List service orders",
            description = "paymentStatus matches approved active and completed orders; "
                    + "cancellationRequested=true keeps the orders with a pending cancellation request, false the others; "
                    + "productId keeps the orders with an item of that product; "
                    + "the periods (createdFrom/createdTo on the opening date, completedFrom/completedTo on the "
                    + "completion date, expectedFrom/expectedTo on the expected delivery date, yyyy-MM-dd) are inclusive; "
                    + "sort accepts id, createdAt, completedAt, expectedDeliveryAt, status, totalAmount, client.name, "
                    + "vehicle.licensePlate, vehicle.model and responsible.name")
    public ResponseEntity<Page<ServiceOrderResponse>> findAll(
            @RequestParam(required = false) String search,
            @RequestParam(required = false) ServiceOrderStatus status,
            @RequestParam(required = false) PaymentStatus paymentStatus,
            @RequestParam(required = false) Long responsibleId,
            @RequestParam(required = false) Boolean cancellationRequested,
            @RequestParam(required = false) Long clientId,
            @RequestParam(required = false) Long vehicleId,
            @RequestParam(required = false) Long productId,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate createdFrom,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate createdTo,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate completedFrom,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate completedTo,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate expectedFrom,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate expectedTo,
            @PageableDefault(size = 20, sort = "createdAt", direction = Sort.Direction.DESC) Pageable pageable,
            @AuthenticationPrincipal User currentUser) {
        ServiceOrderFilter filter = new ServiceOrderFilter(search, status, paymentStatus, responsibleId,
                cancellationRequested, clientId, vehicleId, productId, createdFrom, createdTo, completedFrom,
                completedTo, expectedFrom, expectedTo);
        return ResponseEntity.ok(serviceOrderService.findAll(filter, pageable, currentUser));
    }

    @GetMapping("/{id}")
    @Operation(summary = "Find service order by ID")
    public ResponseEntity<ServiceOrderResponse> findById(
            @PathVariable Long id,
            @AuthenticationPrincipal User currentUser) {
        return ResponseEntity.ok(serviceOrderService.findById(id, currentUser));
    }

    @GetMapping("/vehicle/{vehicleId}")
    @Operation(summary = "Find service orders by vehicle")
    public ResponseEntity<Page<ServiceOrderResponse>> findByVehicle(
            @PathVariable Long vehicleId,
            @PageableDefault(size = 20, sort = "createdAt", direction = Sort.Direction.DESC) Pageable pageable,
            @AuthenticationPrincipal User currentUser) {
        return ResponseEntity.ok(serviceOrderService.findByVehicle(vehicleId, pageable, currentUser));
    }

    @GetMapping("/count")
    @Operation(summary = "Count service orders by status")
    public ResponseEntity<Map<String, Long>> countByStatus(@RequestParam ServiceOrderStatus status) {
        return ResponseEntity.ok(Map.of("count", serviceOrderService.countByStatus(status)));
    }

    @PostMapping
    @AdminOrOperator
    @Operation(summary = "Create service order")
    public ResponseEntity<ServiceOrderResponse> create(
            @Valid @RequestBody ServiceOrderRequest request,
            @AuthenticationPrincipal User currentUser) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(serviceOrderService.create(request, currentUser));
    }

    @PutMapping("/{id}")
    @Operation(summary = "Update service order")
    public ResponseEntity<ServiceOrderResponse> update(
            @PathVariable Long id,
            @Valid @RequestBody ServiceOrderRequest request,
            @AuthenticationPrincipal User currentUser) {
        return ResponseEntity.ok(serviceOrderService.update(id, request, currentUser));
    }

    @PostMapping("/{id}/items")
    @Operation(summary = "Add item to service order")
    public ResponseEntity<ServiceOrderResponse> addItem(
            @PathVariable Long id,
            @Valid @RequestBody ServiceOrderItemRequest itemRequest,
            @AuthenticationPrincipal User currentUser) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(serviceOrderService.addItem(id, itemRequest, currentUser));
    }

    @DeleteMapping("/{id}/items/{itemId}")
    @Operation(summary = "Remove item from service order")
    public ResponseEntity<ServiceOrderResponse> removeItem(
            @PathVariable Long id,
            @PathVariable Long itemId,
            @AuthenticationPrincipal User currentUser) {
        return ResponseEntity.ok(serviceOrderService.removeItem(id, itemId, currentUser));
    }

    @GetMapping("/{id}/decisions")
    @Operation(summary = "List the approval and rejection decisions of a service order",
            description = "Oldest first; includes initial quote and addendum decisions")
    public ResponseEntity<List<ServiceOrderDecisionResponse>> findDecisions(@PathVariable Long id) {
        return ResponseEntity.ok(serviceOrderService.findDecisions(id));
    }

    @PostMapping("/{id}/approval")
    @AdminOrOperator
    @Operation(summary = "Approve the quote or addendum of a service order",
            description = "Moves the order from QUOTE to OPEN and takes the parts out of stock; "
                    + "addendum approval deducts pending parts and preserves status; if any part lacks stock nothing changes")
    public ResponseEntity<ServiceOrderResponse> approve(
            @PathVariable Long id,
            @AuthenticationPrincipal User currentUser) {
        return ResponseEntity.ok(serviceOrderService.approve(id, currentUser));
    }

    @PostMapping("/{id}/rejection")
    @AdminOrOperator
    @Operation(summary = "Reject the quote or addendum of a service order",
            description = "Moves a quote to REJECTED or removes pending addendum items; the reason is optional")
    public ResponseEntity<ServiceOrderResponse> reject(
            @PathVariable Long id,
            @Valid @RequestBody(required = false) ServiceOrderRejectionRequest request,
            @AuthenticationPrincipal User currentUser) {
        String reason = request == null ? null : request.reason();
        return ResponseEntity.ok(serviceOrderService.reject(id, reason, currentUser));
    }

    @GetMapping("/{id}/cancellation-requests")
    @Operation(summary = "List the cancellation requests of a service order",
            description = "Oldest first, including the ones already approved, denied or closed automatically")
    public ResponseEntity<List<ServiceOrderCancellationRequestResponse>> findCancellationRequests(
            @PathVariable Long id) {
        return ResponseEntity.ok(serviceOrderService.findCancellationRequests(id));
    }

    @PostMapping("/{id}/cancellation-requests")
    @Operation(summary = "Request the cancellation of a service order",
            description = "Allowed to admins, operators and the responsible mechanic; "
                    + "an admin or operator then approves or denies it")
    public ResponseEntity<ServiceOrderResponse> requestCancellation(
            @PathVariable Long id,
            @Valid @RequestBody ServiceOrderCancellationReasonRequest request,
            @AuthenticationPrincipal User currentUser) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(serviceOrderService.requestCancellation(id, request.reason(), currentUser));
    }

    @PostMapping("/{id}/cancellation-requests/approval")
    @AdminOrOperator
    @Operation(summary = "Approve the pending cancellation request of a service order",
            description = "Cancels the order exactly like a status change to CANCELLED")
    public ResponseEntity<ServiceOrderResponse> approveCancellation(
            @PathVariable Long id,
            @AuthenticationPrincipal User currentUser) {
        return ResponseEntity.ok(serviceOrderService.approveCancellation(id, currentUser));
    }

    @PostMapping("/{id}/cancellation-requests/denial")
    @AdminOrOperator
    @Operation(summary = "Deny the pending cancellation request of a service order",
            description = "The order is left untouched; the reason is optional")
    public ResponseEntity<ServiceOrderResponse> denyCancellation(
            @PathVariable Long id,
            @Valid @RequestBody(required = false) ServiceOrderCancellationDenialRequest request,
            @AuthenticationPrincipal User currentUser) {
        String reason = request == null ? null : request.reason();
        return ResponseEntity.ok(serviceOrderService.denyCancellation(id, reason, currentUser));
    }

    @PatchMapping("/{id}/status")
    @Operation(summary = "Change the status of a service order",
            description = "Approving or rejecting a quote has its own endpoints; here a quote can only be cancelled; "
                    + "a mechanic cannot cancel, the cancellation is requested instead")
    public ResponseEntity<ServiceOrderResponse> changeStatus(
            @PathVariable Long id,
            @Valid @RequestBody ServiceOrderStatusRequest request,
            @AuthenticationPrincipal User currentUser) {

        ServiceOrderStatus newStatus;
        try {
            newStatus = ServiceOrderStatus.valueOf(request.status().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            throw new BusinessException("Status inválido: '" + request.status() + "'. Valores aceitos: "
                    + Arrays.toString(ServiceOrderStatus.values()));
        }

        return ResponseEntity.ok(serviceOrderService.changeStatus(id, newStatus, currentUser));
    }
}
