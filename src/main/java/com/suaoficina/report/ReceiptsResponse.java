package com.suaoficina.report;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

public record ReceiptsResponse(LocalDate startDate, LocalDate endDate, BigDecimal totalReceived,
        long paymentCount, List<PaymentMethodTotal> byMethod, BigDecimal reversedTotal, BigDecimal salesTotal) {}
