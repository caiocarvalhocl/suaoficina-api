package com.suaoficina.serviceorder;

import lombok.Builder;

import java.time.LocalDateTime;

@Builder
public record ServiceOrderCancellationRequestResponse(
        Long id,
        Long serviceOrderId,
        String reason,
        ServiceOrderCancellationRequestStatus status,
        Long requestedByUserId,
        String requestedByUserName,
        LocalDateTime requestedAt,
        Long decidedByUserId,
        String decidedByUserName,
        LocalDateTime decidedAt,
        String decisionReason) {

    public static ServiceOrderCancellationRequestResponse fromEntity(ServiceOrderCancellationRequest request) {
        return ServiceOrderCancellationRequestResponse.builder()
                .id(request.getId())
                .serviceOrderId(request.getServiceOrder().getId())
                .reason(request.getReason())
                .status(request.getStatus())
                .requestedByUserId(request.getRequestedBy().getId())
                .requestedByUserName(request.getRequestedBy().getName())
                .requestedAt(request.getRequestedAt())
                .decidedByUserId(request.getDecidedBy() != null ? request.getDecidedBy().getId() : null)
                .decidedByUserName(request.getDecidedBy() != null ? request.getDecidedBy().getName() : null)
                .decidedAt(request.getDecidedAt())
                .decisionReason(request.getDecisionReason())
                .build();
    }
}
