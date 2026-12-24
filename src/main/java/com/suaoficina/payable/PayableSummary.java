package com.suaoficina.payable;

import java.math.BigDecimal;

public record PayableSummary(long openCount, BigDecimal openTotal, long overdueCount,
        BigDecimal overdueTotal, BigDecimal dueTodayTotal, BigDecimal dueNext7DaysTotal,
        BigDecimal paidThisMonthTotal) {}
