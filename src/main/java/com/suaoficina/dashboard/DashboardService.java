package com.suaoficina.dashboard;

import com.suaoficina.agenda.AgendaService;

import com.suaoficina.client.ClientRepository;
import com.suaoficina.payable.PayableService;
import com.suaoficina.payment.PaymentService;
import com.suaoficina.payment.PaymentReversalApprovalRequestStatus;
import com.suaoficina.product.ProductRepository;
import com.suaoficina.serviceorder.*;
import com.suaoficina.user.Role;
import com.suaoficina.user.User;
import com.suaoficina.vehicle.VehicleRepository;
import com.suaoficina.vehicle.VehicleRevisionService;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.time.Clock;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

@Service
@RequiredArgsConstructor
public class DashboardService {
    private static final List<ServiceOrderStatus> PENDING = List.of(ServiceOrderStatus.QUOTE,
            ServiceOrderStatus.OPEN, ServiceOrderStatus.IN_PROGRESS, ServiceOrderStatus.WAITING_PARTS);

    private final ServiceOrderRepository orders;
    private final ClientRepository clients;
    private final VehicleRepository vehicles;
    private final ProductRepository products;
    private final PaymentService payments;
    private final ServiceOrderCancellationRequestRepository cancellations;
    private final VehicleRevisionService revisions;
    private final Clock clock;
    private final PayableService payables;
    private final AgendaService agenda;

    @Transactional(readOnly = true)
    public DashboardSummary summary(User user) {
        boolean mechanic = user.getRole() == Role.MECANICO;
        boolean admin = user.getRole() == Role.ADMIN;
        Long responsibleId = mechanic ? user.getId() : null;
        Map<ServiceOrderStatus, Long> counts = new EnumMap<>(ServiceOrderStatus.class);
        PENDING.forEach(status -> counts.put(status, 0L));
        orders.dashboardCounts(responsibleId).stream().filter(row -> PENDING.contains(row.status()))
                .forEach(row -> counts.put(row.status(), row.count()));
        var requestPage = PageRequest.of(0, 5, Sort.by(Sort.Direction.DESC, "requestedAt", "id"));
        return new DashboardSummary(
                mechanic ? null : clients.countActiveClients(),
                mechanic ? null : vehicles.countActiveVehicles(),
                counts, orders.dashboardOrders(PENDING, responsibleId, PageRequest.of(0, 6)),
                products.countLowStockProducts(), products.dashboardLowStock(PageRequest.of(0, 10)),
                admin ? payments.findReversalRequests(PaymentReversalApprovalRequestStatus.PENDING, requestPage) : null,
                mechanic ? null : cancellations.findByStatus(ServiceOrderCancellationRequestStatus.PENDING, requestPage)
                        .map(ServiceOrderCancellationRequestResponse::fromEntity),
                admin ? revenue() : null,
                revisions.findDueForRevision(PageRequest.of(0, 10), !mechanic),
                admin ? payableSummary() : null, agenda.counts(user));
    }

    private DashboardSummary.Payables payableSummary() {
        var summary = payables.summary();
        return new DashboardSummary.Payables(summary.overdueCount(), summary.overdueTotal(), summary.dueNext7DaysTotal());
    }
    private DashboardSummary.Revenue revenue() {
        YearMonth month = YearMonth.from(LocalDate.now(clock));
        var totals = orders.totalsOfCompletedBetween(month.atDay(1).atStartOfDay(),
                month.plusMonths(1).atDay(1).atStartOfDay());
        return new DashboardSummary.Revenue(month.atDay(1), month.atEndOfMonth(),
                totals.orderCount(), totals.totalAmount());
    }
}
