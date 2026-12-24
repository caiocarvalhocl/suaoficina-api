package com.suaoficina.vehicle;

import lombok.Builder;

import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;

@Builder
public record VehicleRevisionResponse(
        Long clientId,
        String clientName,
        String clientPhone,
        Long vehicleId,
        String licensePlate,
        String brand,
        String model,
        Long lastServiceOrderId,
        LocalDate lastServiceDate,
        Integer lastServiceMileage,
        Integer currentMileage,
        Integer revisionIntervalMonths,
        Integer revisionIntervalKm,
        long monthsSinceLastService,
        Integer kmSinceLastService,
        List<RevisionCriterion> triggeredBy) {

    public static VehicleRevisionResponse fromRow(VehicleRevisionRow row, LocalDate today, boolean includeClientPhone) {
        LocalDate lastServiceDate = row.lastServiceAt().toLocalDate();
        long months = ChronoUnit.MONTHS.between(lastServiceDate, today);
        Integer km = kilometersSince(row);

        return VehicleRevisionResponse.builder()
                .clientId(row.clientId())
                .clientName(row.clientName())
                .clientPhone(includeClientPhone ? row.clientPhone() : null)
                .vehicleId(row.vehicleId())
                .licensePlate(row.licensePlate())
                .brand(row.brand())
                .model(row.model())
                .lastServiceOrderId(row.lastServiceOrderId())
                .lastServiceDate(lastServiceDate)
                .lastServiceMileage(row.lastServiceMileage())
                .currentMileage(row.currentMileage())
                .revisionIntervalMonths(row.revisionIntervalMonths())
                .revisionIntervalKm(row.revisionIntervalKm())
                .monthsSinceLastService(months)
                .kmSinceLastService(km)
                .triggeredBy(triggeredCriteria(row, months, km))
                .build();
    }

    private static Integer kilometersSince(VehicleRevisionRow row) {
        if (row.currentMileage() == null || row.lastServiceMileage() == null) return null;

        return row.currentMileage() - row.lastServiceMileage();
    }

    private static List<RevisionCriterion> triggeredCriteria(VehicleRevisionRow row, long months, Integer km) {
        List<RevisionCriterion> criteria = new ArrayList<>();
        if (row.revisionIntervalMonths() != null && months >= row.revisionIntervalMonths()) {
            criteria.add(RevisionCriterion.MONTHS);
        }
        if (row.revisionIntervalKm() != null && km != null && km >= row.revisionIntervalKm()) {
            criteria.add(RevisionCriterion.KM);
        }
        return criteria;
    }
}
