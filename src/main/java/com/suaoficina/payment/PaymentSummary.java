package com.suaoficina.payment;

import com.suaoficina.serviceorder.ServiceOrder;

import java.math.BigDecimal;

public record PaymentSummary(PaymentStatus status, BigDecimal paidAmount, BigDecimal remainingAmount) {

    public static PaymentSummary of(ServiceOrder order, BigDecimal paid) {
        if (!order.acceptsPayments()) {
            return null;
        }
        BigDecimal paidAmount = paid == null ? BigDecimal.ZERO : paid;
        BigDecimal total = order.payableTotal();
        BigDecimal remaining = total.subtract(paidAmount);
        return new PaymentSummary(statusOf(total, paidAmount), paidAmount, remaining);
    }

    private static PaymentStatus statusOf(BigDecimal total, BigDecimal paid) {
        if (paid.compareTo(total) >= 0) {
            return PaymentStatus.PAID;
        }
        return paid.signum() == 0 ? PaymentStatus.UNPAID : PaymentStatus.PARTIAL;
    }
}
