package com.suaoficina.payment;

import com.suaoficina.user.User;

import java.math.BigDecimal;
import java.time.LocalDateTime;

public record PaymentReversalRequestResponse(
        Long id,
        Long orderId,
        Long paymentId,
        BigDecimal amount,
        PaymentMethod method,
        String reason,
        PaymentReversalApprovalRequestStatus status,
        UserReference requestedBy,
        LocalDateTime requestedAt,
        UserReference decidedBy,
        LocalDateTime decidedAt,
        String denialReason) {

    public record UserReference(Long id, String name) {
        static UserReference fromEntity(User user) {
            return user == null ? null : new UserReference(user.getId(), user.getName());
        }
    }

    public static PaymentReversalRequestResponse fromEntity(PaymentReversalApprovalRequest request) {
        Payment payment = request.getPayment();
        return new PaymentReversalRequestResponse(request.getId(), payment.getServiceOrder().getId(),
                payment.getId(), payment.getAmount(), payment.getMethod(), request.getReason(),
                request.getStatus(), UserReference.fromEntity(request.getRequestedBy()), request.getRequestedAt(),
                UserReference.fromEntity(request.getDecidedBy()), request.getDecidedAt(), request.getDenialReason());
    }
}
