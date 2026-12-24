package com.suaoficina.serviceorder;

import com.suaoficina.payment.PaymentStatus;

import java.time.LocalDate;

public record ServiceOrderFilter(
        String search,
        ServiceOrderStatus status,
        PaymentStatus paymentStatus,
        Long responsibleId,
        Boolean cancellationRequested,
        Long clientId,
        Long vehicleId,
        Long productId,
        LocalDate createdFrom,
        LocalDate createdTo,
        LocalDate completedFrom,
        LocalDate completedTo,
        LocalDate expectedFrom,
        LocalDate expectedTo) {
}
