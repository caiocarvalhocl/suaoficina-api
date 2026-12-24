package com.suaoficina.report;

import com.suaoficina.exception.BusinessException;
import com.suaoficina.payable.PayableRepository;
import com.suaoficina.payment.PaymentMethod;
import com.suaoficina.payment.PaymentRepository;
import com.suaoficina.sale.SalePaymentRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.util.Arrays;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Objects;

@Service
@RequiredArgsConstructor
public class FinancialReportService {
    private final PaymentRepository payments;
    private final SalePaymentRepository salePayments;
    private final PayableRepository payables;
    private final DelinquencyRepository delinquency;
    private final Clock clock;

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public ReceiptsResponse receipts(LocalDate startDate, LocalDate endDate) {
        RevenueReportService.assertValidPeriod(startDate, endDate);
        var start = startDate.atStartOfDay();
        var end = endDate.plusDays(1).atStartOfDay();
        var sales = salePayments.receivedBetween(start, end);
        var combined = new ArrayList<>(payments.receivedBetween(start, end));
        combined.addAll(sales);
        var groups = allMethods(combined);
        return new ReceiptsResponse(startDate, endDate, total(groups),
                groups.stream().mapToLong(PaymentMethodTotal::count).sum(), groups,
                payments.reversedBetween(start, end).add(salePayments.reversedBetween(start, end)).setScale(2),
                total(sales));
    }

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public DelinquencyResponse delinquency(String search, int minDaysOverdue, Pageable pageable) {
        if (minDaysOverdue < 0) {
            throw new BusinessException("O mínimo de dias em atraso não pode ser negativo");
        }
        return delinquency.find(Objects.requireNonNullElse(search, "").trim().toLowerCase(Locale.ROOT),
                minDaysOverdue, LocalDate.now(clock), pageable);
    }

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public DailyCashResponse dailyCash(LocalDate date, boolean admin) {
        LocalDate today = LocalDate.now(clock);
        LocalDate day = Objects.requireNonNullElse(date, today);
        if (day.isAfter(today)) {
            throw new BusinessException("Data não pode ser futura");
        }
        var receipts = receipts(day, day);
        BigDecimal net = receipts.totalReceived().subtract(receipts.reversedTotal());
        if (!admin) {
            return new DailyCashResponse(day, receipts.totalReceived(), receipts.byMethod(),
                    receipts.reversedTotal(), net, null, null, null, receipts.salesTotal());
        }
        var paid = allMethods(payables.paidBetween(day.atStartOfDay(), day.plusDays(1).atStartOfDay()));
        BigDecimal paidTotal = total(paid);
        return new DailyCashResponse(day, receipts.totalReceived(), receipts.byMethod(),
                receipts.reversedTotal(), net, paidTotal, paid, net.subtract(paidTotal), receipts.salesTotal());
    }

    private List<PaymentMethodTotal> allMethods(List<PaymentMethodTotal> groups) {
        var byMethod = new EnumMap<PaymentMethod, PaymentMethodTotal>(PaymentMethod.class);
        groups.forEach(group -> byMethod.merge(group.method(),
                new PaymentMethodTotal(group.method(), group.count(), group.total().setScale(2)),
                (first, second) -> new PaymentMethodTotal(first.method(), first.count() + second.count(),
                        first.total().add(second.total()))));
        return Arrays.stream(PaymentMethod.values())
                .map(method -> byMethod.getOrDefault(method, new PaymentMethodTotal(method, 0, BigDecimal.ZERO.setScale(2))))
                .toList();
    }

    private BigDecimal total(List<PaymentMethodTotal> groups) {
        return groups.stream().map(PaymentMethodTotal::total).reduce(BigDecimal.ZERO.setScale(2), BigDecimal::add);
    }
}
