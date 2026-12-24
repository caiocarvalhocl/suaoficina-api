package com.suaoficina.serviceorder;

import java.math.BigDecimal;

public record CompletedOrderTotals(
        Long orderCount,
        BigDecimal servicesAmount,
        BigDecimal partsAmount,
        BigDecimal discountAmount,
        BigDecimal totalAmount) {

    public CompletedOrderTotals {
        orderCount = orderCount == null ? 0L : orderCount;
        servicesAmount = servicesAmount == null ? BigDecimal.ZERO : servicesAmount;
        partsAmount = partsAmount == null ? BigDecimal.ZERO : partsAmount;
        discountAmount = discountAmount == null ? BigDecimal.ZERO : discountAmount;
        totalAmount = totalAmount == null ? BigDecimal.ZERO : totalAmount;
    }
}
