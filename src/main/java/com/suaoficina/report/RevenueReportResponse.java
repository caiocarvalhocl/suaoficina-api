package com.suaoficina.report;

import lombok.Builder;

import java.math.BigDecimal;
import java.time.LocalDate;

@Builder
public record RevenueReportResponse(
        LocalDate startDate,
        LocalDate endDate,
        long orderCount,
        BigDecimal totalRevenue,
        long salesCount,
        BigDecimal salesRevenue,
        BigDecimal combinedRevenue,
        BigDecimal averageTicket,
        BigDecimal servicesAmount,
        BigDecimal partsAmount,
        BigDecimal discountAmount,
        BigDecimal costAmount,
        BigDecimal marginAmount,
        long itemsWithUnknownCost,
        long ordersWithUnknownCost) {
}
