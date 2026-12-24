package com.suaoficina.vehicle;

import java.time.LocalDate;

public record VehicleFilter(
        String search,
        Boolean active,
        Long clientId,
        String brand,
        String model,
        String year,
        LocalDate createdFrom,
        LocalDate createdTo) {
}
