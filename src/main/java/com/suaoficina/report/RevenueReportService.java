package com.suaoficina.report;

import com.suaoficina.exception.BusinessException;
import com.suaoficina.sale.SaleRepository;
import com.suaoficina.serviceorder.CompletedItemCostTotals;
import com.suaoficina.serviceorder.CompletedOrderTotals;
import com.suaoficina.serviceorder.ServiceOrderItemRepository;
import com.suaoficina.serviceorder.ServiceOrderRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.annotation.Isolation;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.LocalDateTime;

@Service
@RequiredArgsConstructor
public class RevenueReportService {

    private static final int MONEY_SCALE = 2;

    private final ServiceOrderRepository serviceOrderRepository;
    private final ServiceOrderItemRepository serviceOrderItemRepository;
    private final SaleRepository saleRepository;

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public RevenueReportResponse revenue(LocalDate startDate, LocalDate endDate) {
        assertValidPeriod(startDate, endDate);
        LocalDateTime start = startDate.atStartOfDay();
        LocalDateTime endExclusive = endDate.plusDays(1).atStartOfDay();

        CompletedOrderTotals orders = serviceOrderRepository.totalsOfCompletedBetween(start, endExclusive);
        CompletedItemCostTotals costs = serviceOrderItemRepository.costTotalsOfCompletedBetween(start, endExclusive);
        var sales = saleRepository.totalsBetween(start, endExclusive);

        return RevenueReportResponse.builder()
                .startDate(startDate)
                .endDate(endDate)
                .orderCount(orders.orderCount())
                .totalRevenue(money(orders.totalAmount()))
                .salesCount(sales.count())
                .salesRevenue(money(sales.revenue()))
                .combinedRevenue(money(orders.totalAmount().add(sales.revenue())))
                .averageTicket(averageTicket(orders))
                .servicesAmount(money(orders.servicesAmount()))
                .partsAmount(money(orders.partsAmount()))
                .discountAmount(money(orders.discountAmount()))
                .costAmount(money(costs.knownCostAmount()))
                .marginAmount(money(orders.totalAmount().subtract(costs.knownCostAmount())))
                .itemsWithUnknownCost(costs.itemsWithUnknownCost())
                .ordersWithUnknownCost(costs.ordersWithUnknownCost())
                .build();
    }

    static void assertValidPeriod(LocalDate startDate, LocalDate endDate) {
        if (startDate == null) {
            throw new BusinessException("Data inicial é obrigatória");
        }
        if (endDate == null) {
            throw new BusinessException("Data final é obrigatória");
        }
        if (startDate.isAfter(endDate)) {
            throw new BusinessException("A data inicial não pode ser posterior à data final");
        }
    }

    private BigDecimal averageTicket(CompletedOrderTotals orders) {
        if (orders.orderCount() == 0) {
            return money(BigDecimal.ZERO);
        }
        return orders.totalAmount().divide(BigDecimal.valueOf(orders.orderCount()), MONEY_SCALE, RoundingMode.HALF_UP);
    }

    private BigDecimal money(BigDecimal value) {
        return value.setScale(MONEY_SCALE, RoundingMode.HALF_UP);
    }
}
