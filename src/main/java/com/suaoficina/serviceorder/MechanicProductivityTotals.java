package com.suaoficina.serviceorder;

import java.math.BigDecimal;

public interface MechanicProductivityTotals {

    Long getMechanicId();

    String getMechanicName();

    long getCompletedOrders();

    BigDecimal getLaborRevenue();

    BigDecimal getTotalRevenue();

    BigDecimal getCommissionPercent();

    BigDecimal getCommissionAmount();

    long getApprovedOrders();

    BigDecimal getCompletionSeconds();
}
