package com.suaoficina.vehicle;

import java.time.LocalDateTime;

public record VehicleRevisionRow(
        Long clientId,
        String clientName,
        String clientPhone,
        Long vehicleId,
        String licensePlate,
        String brand,
        String model,
        Integer currentMileage,
        Integer revisionIntervalMonths,
        Integer revisionIntervalKm,
        Long lastServiceOrderId,
        LocalDateTime lastServiceAt,
        Integer lastServiceMileage) {
}
