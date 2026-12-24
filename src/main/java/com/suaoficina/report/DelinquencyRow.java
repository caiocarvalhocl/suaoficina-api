package com.suaoficina.report;

import java.math.BigDecimal;
import java.time.LocalDateTime;

public record DelinquencyRow(Long orderId, Long clientId, String clientName, String clientPhone,
        String vehiclePlate, BigDecimal totalAmount, BigDecimal paidAmount, BigDecimal balance,
        LocalDateTime completedAt, long daysSinceCompletion) {}
