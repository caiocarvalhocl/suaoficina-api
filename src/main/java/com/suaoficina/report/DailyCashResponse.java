package com.suaoficina.report;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

public record DailyCashResponse(LocalDate date, BigDecimal totalReceived, List<PaymentMethodTotal> byMethod,
        BigDecimal reversedTotal, BigDecimal netReceived, BigDecimal payablesPaidTotal,
        List<PaymentMethodTotal> payablesByMethod, BigDecimal balance, BigDecimal salesTotal) {}
