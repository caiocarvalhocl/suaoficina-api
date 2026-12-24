package com.suaoficina.payment;

import lombok.Builder;

import java.math.BigDecimal;
import java.time.LocalDateTime;

@Builder
public record PaymentResponse(
        Long id,
        Long serviceOrderId,
        BigDecimal amount,
        PaymentMethod method,
        LocalDateTime paidAt,
        Long userId,
        String userName,
        LocalDateTime createdAt,
        boolean reversed,
        LocalDateTime reversedAt,
        Long reversedByUserId,
        String reversedByUserName,
        String reversalReason,
        boolean reversalRequestPending) {

    public static PaymentResponse fromEntity(Payment payment, boolean reversalRequestPending) {
        return PaymentResponse.builder()
                .id(payment.getId())
                .serviceOrderId(payment.getServiceOrder().getId())
                .amount(payment.getAmount())
                .method(payment.getMethod())
                .paidAt(payment.getPaidAt())
                .userId(payment.getUser().getId())
                .userName(payment.getUser().getName())
                .createdAt(payment.getCreatedAt())
                .reversed(payment.isReversed())
                .reversedAt(payment.getReversedAt())
                .reversedByUserId(payment.getReversedBy() != null ? payment.getReversedBy().getId() : null)
                .reversedByUserName(payment.getReversedBy() != null ? payment.getReversedBy().getName() : null)
                .reversalReason(payment.getReversalReason())
                .reversalRequestPending(reversalRequestPending)
                .build();
    }
}
