package com.suaoficina.vehicle;

import java.time.LocalDateTime;
import lombok.Builder;

@Builder
public record VehicleResponse(
        Long id,
        Long clientId,
        String clientName,
        String licensePlate,
        String brand,
        String model,
        String year,
        String color,
        String chassisNumber,
        Integer currentMileage,
        Integer revisionIntervalMonths,
        Integer revisionIntervalKm,
        String notes,
        Boolean active,
        LocalDateTime createdAt) {

    public static VehicleResponse fromEntity(Vehicle vehicle) {
        return VehicleResponse.builder()
                .id(vehicle.getId()).clientId(vehicle.getClient().getId())
                .clientName(vehicle.getClient().getName()).licensePlate(vehicle.getLicensePlate())
                .brand(vehicle.getBrand()).model(vehicle.getModel()).year(vehicle.getYear())
                .color(vehicle.getColor()).chassisNumber(vehicle.getChassisNumber())
                .currentMileage(vehicle.getCurrentMileage())
                .revisionIntervalMonths(vehicle.getRevisionIntervalMonths())
                .revisionIntervalKm(vehicle.getRevisionIntervalKm()).notes(vehicle.getNotes())
                .active(vehicle.getActive()).createdAt(vehicle.getCreatedAt())
                .build();
    }
}
