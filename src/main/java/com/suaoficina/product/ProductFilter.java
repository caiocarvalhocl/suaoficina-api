package com.suaoficina.product;

import java.time.LocalDate;

public record ProductFilter(
        String search,
        Boolean active,
        Long categoryId,
        StockSituation stockSituation,
        MovementType movementType,
        LocalDate movementFrom,
        LocalDate movementTo) {
}
