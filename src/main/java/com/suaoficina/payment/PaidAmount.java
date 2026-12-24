package com.suaoficina.payment;

import java.math.BigDecimal;

public record PaidAmount(Long serviceOrderId, BigDecimal amount) {
}
