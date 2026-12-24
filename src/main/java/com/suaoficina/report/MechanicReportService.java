package com.suaoficina.report;

import com.suaoficina.serviceorder.MechanicProductivityTotals;
import com.suaoficina.serviceorder.ServiceOrderRepository;
import com.suaoficina.user.Role;
import com.suaoficina.user.User;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

@Service
@RequiredArgsConstructor
public class MechanicReportService {

    private static final BigDecimal SECONDS_PER_HOUR = BigDecimal.valueOf(3600);

    private final ServiceOrderRepository serviceOrderRepository;

    @Transactional(readOnly = true)
    public MechanicReportResponse mechanics(LocalDate from, LocalDate to, User viewer) {
        RevenueReportService.assertValidPeriod(from, to);
        Long responsibleId = viewer.getRole() == Role.MECANICO ? viewer.getId() : null;
        boolean showRevenue = viewer.isAdmin();
        List<MechanicProductivityTotals> groups = serviceOrderRepository.productivityOfCompletedBetween(
                from.atStartOfDay(), to.plusDays(1).atStartOfDay(), responsibleId);
        List<MechanicReportResponse.Mechanic> mechanics = new ArrayList<>();
        long completedOrders = 0;
        long approvedOrders = 0;
        BigDecimal laborRevenue = BigDecimal.ZERO;
        BigDecimal totalRevenue = BigDecimal.ZERO;
        BigDecimal completionSeconds = BigDecimal.ZERO;

        for (MechanicProductivityTotals group : groups) {
            mechanics.add(new MechanicReportResponse.Mechanic(
                    group.getMechanicId(), group.getMechanicName(), group.getCompletedOrders(),
                    visibleMoney(group.getCommissionPercent(), showRevenue),
                    visibleMoney(group.getCommissionAmount(), showRevenue),
                    visibleMoney(group.getLaborRevenue(), showRevenue),
                    visibleMoney(group.getTotalRevenue().subtract(group.getLaborRevenue()), showRevenue),
                    visibleMoney(group.getTotalRevenue(), showRevenue),
                    averageHours(group.getCompletionSeconds(), group.getApprovedOrders())));
            completedOrders += group.getCompletedOrders();
            approvedOrders += group.getApprovedOrders();
            laborRevenue = laborRevenue.add(group.getLaborRevenue());
            totalRevenue = totalRevenue.add(group.getTotalRevenue());
            completionSeconds = completionSeconds.add(group.getCompletionSeconds());
        }

        return new MechanicReportResponse(from, to, mechanics, new MechanicReportResponse.Totals(
                completedOrders, visibleMoney(laborRevenue, showRevenue),
                visibleMoney(totalRevenue.subtract(laborRevenue), showRevenue),
                visibleMoney(totalRevenue, showRevenue), averageHours(completionSeconds, approvedOrders)));
    }

    private BigDecimal visibleMoney(BigDecimal amount, boolean showRevenue) {
        return showRevenue && amount != null ? amount.setScale(2, RoundingMode.HALF_UP) : null;
    }

    private BigDecimal averageHours(BigDecimal seconds, long orders) {
        if (orders == 0) {
            return null;
        }
        return seconds.divide(SECONDS_PER_HOUR.multiply(BigDecimal.valueOf(orders)), 1, RoundingMode.HALF_UP);
    }
}
