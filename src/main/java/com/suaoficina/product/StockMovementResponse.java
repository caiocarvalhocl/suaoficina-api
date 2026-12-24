package com.suaoficina.product;

import java.time.LocalDateTime;
import lombok.Builder;
import java.math.BigDecimal;

@Builder(toBuilder = true)
public record StockMovementResponse(
        Long id,
        Long productId,
        String productName,
        MovementType type,
        Integer quantity,
        Integer previousQuantity,
        Integer newQuantity,
        String reason,
        String userName,
        LocalDateTime createdAt,
        Long supplierId,
        String supplierName,
        BigDecimal unitCost,
        BigDecimal costPriceBefore,
        BigDecimal costPriceAfter,
        String invoiceNumber,
        Long saleId) {

    public StockMovementResponse withoutPurchaseDetails() {
        return toBuilder().supplierId(null).supplierName(null).unitCost(null).costPriceBefore(null).costPriceAfter(null).invoiceNumber(null).build();
    }

    public static StockMovementResponse fromEntity(StockMovement movement) {
        return StockMovementResponse.builder()
                .id(movement.getId())
                .productId(movement.getProduct().getId())
                .productName(movement.getProduct().getName())
                .type(movement.getType())
                .quantity(movement.getQuantity())
                .previousQuantity(movement.getPreviousQuantity())
                .newQuantity(movement.getNewQuantity())
                .reason(movement.getReason())
                .userName(movement.getUser() != null ? movement.getUser().getName() : null)
                .supplierId(movement.getSupplier() != null ? movement.getSupplier().getId() : null)
                .supplierName(movement.getSupplier() != null ? movement.getSupplier().getName() : null)
                .unitCost(movement.getUnitCost())
                .costPriceBefore(movement.getCostPriceBefore())
                .costPriceAfter(movement.getCostPriceAfter())
                .invoiceNumber(movement.getInvoiceNumber())
                .saleId(movement.getSale() != null ? movement.getSale().getId() : null)
                .createdAt(movement.getCreatedAt())
                .build();
    }
}
