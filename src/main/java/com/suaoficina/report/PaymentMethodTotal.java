package com.suaoficina.report;

import com.suaoficina.payment.PaymentMethod;
import java.math.BigDecimal;

public record PaymentMethodTotal(PaymentMethod method, long count, BigDecimal total) {}
