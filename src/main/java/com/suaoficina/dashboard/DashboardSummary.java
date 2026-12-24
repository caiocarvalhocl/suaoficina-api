package com.suaoficina.dashboard;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.suaoficina.agenda.AgendaCounts;
import com.suaoficina.payment.PaymentReversalRequestResponse;
import com.suaoficina.serviceorder.ServiceOrderCancellationRequestResponse;
import com.suaoficina.serviceorder.ServiceOrderStatus;
import com.suaoficina.vehicle.VehicleRevisionResponse;
import org.springframework.data.domain.Page;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

public record DashboardSummary(
        Long clients, Long vehicles, Map<ServiceOrderStatus, Long> pendingCounts,
        List<DashboardOrderCard> recentOrders, long lowStockCount, List<DashboardStockCard> lowStockProducts,
        Page<PaymentReversalRequestResponse> reversals,
        Page<ServiceOrderCancellationRequestResponse> cancellations,
        Revenue revenue, Page<VehicleRevisionResponse> revisions,
        @JsonInclude(JsonInclude.Include.ALWAYS) Payables payables, AgendaCounts agenda) {

    public record Revenue(LocalDate startDate, LocalDate endDate, long orderCount, BigDecimal totalRevenue) {}
    public record Payables(long overdueCount, BigDecimal overdueTotal, BigDecimal dueNext7DaysTotal) {}
}
