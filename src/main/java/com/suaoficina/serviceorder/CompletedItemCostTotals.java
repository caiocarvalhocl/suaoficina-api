package com.suaoficina.serviceorder;

import java.math.BigDecimal;

public record CompletedItemCostTotals(
        BigDecimal knownCostAmount,
        Long itemsWithUnknownCost,
        Long ordersWithUnknownCost) {

    public CompletedItemCostTotals {
        knownCostAmount = knownCostAmount == null ? BigDecimal.ZERO : knownCostAmount;
        itemsWithUnknownCost = itemsWithUnknownCost == null ? 0L : itemsWithUnknownCost;
        ordersWithUnknownCost = ordersWithUnknownCost == null ? 0L : ordersWithUnknownCost;
    }
}
