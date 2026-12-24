package com.suaoficina.serviceorder;


import java.math.BigDecimal;
import lombok.Builder;

@Builder
public record ServiceOrderItemResponse(
        Long id,
        ServiceOrderItemType type,
        Long productId,
        String productName,
        String description,
        Integer quantity,
        BigDecimal unitPrice,
        BigDecimal totalPrice,
        BigDecimal unitCost,
        BigDecimal totalCost,
        ItemCostStatus costStatus,
        boolean pendingApproval,
        Long serviceCatalogId) {

    public static ServiceOrderItemResponse fromEntity(ServiceOrderItem item, boolean includeCost) {
        return ServiceOrderItemResponse.builder()
                .id(item.getId())
                .type(item.getType())
                .productId(item.getProduct() != null ? item.getProduct().getId() : null)
                .productName(item.getProduct() != null ? item.getProduct().getName() : null)
                .serviceCatalogId(item.getServiceCatalogId())
                .description(item.getDescription())
                .quantity(item.getQuantity())
                .unitPrice(item.getUnitPrice())
                .totalPrice(item.getTotalPrice())
                .pendingApproval(item.isPendingApproval())
                .unitCost(includeCost ? item.getUnitCost() : null)
                .totalCost(includeCost ? item.totalCost() : null)
                .costStatus(includeCost ? item.costStatus() : null)
                .build();
    }
}
