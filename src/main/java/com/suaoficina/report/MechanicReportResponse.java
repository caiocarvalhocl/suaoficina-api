package com.suaoficina.report;

import com.fasterxml.jackson.annotation.JsonInclude;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

public record MechanicReportResponse(
        LocalDate from,
        LocalDate to,
        List<Mechanic> mechanics,
        Totals totals) {

    @JsonInclude(JsonInclude.Include.ALWAYS)
    public record Mechanic(
            Long mechanicId,
            String mechanicName,
            long completedOrders,
            BigDecimal commissionPercent,
            BigDecimal commissionAmount,
            BigDecimal laborRevenue,
            BigDecimal partsRevenue,
            BigDecimal totalRevenue,
            BigDecimal averageCompletionHours) {
    }

    @JsonInclude(JsonInclude.Include.ALWAYS)
    public record Totals(
            long completedOrders,
            BigDecimal laborRevenue,
            BigDecimal partsRevenue,
            BigDecimal totalRevenue,
            BigDecimal averageCompletionHours) {
    }
}
