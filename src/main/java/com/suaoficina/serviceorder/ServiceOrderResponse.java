package com.suaoficina.serviceorder;


import com.suaoficina.payment.PaymentStatus;
import com.suaoficina.payment.PaymentSummary;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.stream.Collectors;
import lombok.Builder;

@Builder
public record ServiceOrderResponse(
        Long id,
        Long clientId,
        String clientName,
        Long vehicleId,
        String vehiclePlate,
        String vehicleModel,
        Long userId,
        String userName,
        Long responsibleId,
        String responsibleName,
        ServiceOrderStatus status,
        Integer entryMileage,
        BigDecimal servicesAmount,
        BigDecimal partsAmount,
        BigDecimal discountAmount,
        BigDecimal totalAmount,
        BigDecimal costAmount,
        BigDecimal marginAmount,
        Integer unknownCostItems,
        PaymentStatus paymentStatus,
        BigDecimal paidAmount,
        BigDecimal remainingAmount,
        String notes,
        String reportedProblem,
        FuelLevel fuelLevel,
        String accessories,
        LocalDateTime expectedDeliveryAt,
        Integer warrantyDays,
        String warrantyTerms,
        LocalDateTime createdAt,
        LocalDateTime completedAt,
        LocalDateTime completionNotifiedAt,
        LocalDateTime approvedAt,
        Long approvedByUserId,
        String approvedByUserName,
        BigDecimal approvedTotal,
        BigDecimal pendingAddendumTotal,
        boolean hasPendingAddendum,
        boolean cancellationRequestPending,
        String cancellationRequestReason,
        String cancellationRequestedByUserName,
        LocalDateTime cancellationRequestedAt,
        List<ServiceOrderItemResponse> items) {

    public static ServiceOrderResponse fromEntity(ServiceOrder so, boolean includeCost, PaymentSummary payment,
            ServiceOrderCancellationRequest pendingRequest) {
        return ServiceOrderResponse.builder()
                .id(so.getId())
                .clientId(so.getClient().getId())
                .clientName(so.getClient().getName())
                .vehicleId(so.getVehicle().getId())
                .vehiclePlate(so.getVehicle().getLicensePlate())
                .vehicleModel(so.getVehicle().getBrand() + " " + so.getVehicle().getModel())
                .userId(so.getUser().getId())
                .userName(so.getUser().getName())
                .responsibleId(so.getResponsible() != null ? so.getResponsible().getId() : null)
                .responsibleName(so.getResponsible() != null ? so.getResponsible().getName() : null)
                .status(so.getStatus())
                .entryMileage(so.getEntryMileage())
                .servicesAmount(so.getServicesAmount())
                .partsAmount(so.getPartsAmount())
                .discountAmount(so.getDiscountAmount())
                .totalAmount(so.getTotalAmount())
                .costAmount(includeCost ? so.knownCostAmount() : null)
                .marginAmount(includeCost ? so.marginAmount() : null)
                .unknownCostItems(includeCost ? so.unknownCostItemCount() : null)
                .paymentStatus(payment != null ? payment.status() : null)
                .paidAmount(payment != null ? payment.paidAmount() : null)
                .remainingAmount(payment != null ? payment.remainingAmount() : null)
                .notes(so.getNotes())
                .reportedProblem(so.getReportedProblem())
                .fuelLevel(so.getFuelLevel())
                .accessories(so.getAccessories())
                .expectedDeliveryAt(so.getExpectedDeliveryAt())
                .warrantyDays(so.getWarrantyDays())
                .warrantyTerms(so.getWarrantyTerms())
                .createdAt(so.getCreatedAt())
                .completedAt(so.getCompletedAt())
                .completionNotifiedAt(so.getCompletionNotifiedAt())
                .approvedAt(so.getApprovedAt())
                .approvedByUserId(so.getApprovedBy() != null ? so.getApprovedBy().getId() : null)
                .approvedByUserName(so.getApprovedBy() != null ? so.getApprovedBy().getName() : so.isApproved() ? "Cliente via link" : null)
                .approvedTotal(so.getApprovedTotal())
                .pendingAddendumTotal(so.pendingAddendumTotal())
                .hasPendingAddendum(so.hasPendingAddendum())
                .cancellationRequestPending(pendingRequest != null)
                .cancellationRequestReason(pendingRequest != null ? pendingRequest.getReason() : null)
                .cancellationRequestedByUserName(
                        pendingRequest != null ? pendingRequest.getRequestedBy().getName() : null)
                .cancellationRequestedAt(pendingRequest != null ? pendingRequest.getRequestedAt() : null)
                .items(so.getItems().stream()
                        .map(item -> ServiceOrderItemResponse.fromEntity(item, includeCost))
                        .collect(Collectors.toList()))
                .build();
    }
}
