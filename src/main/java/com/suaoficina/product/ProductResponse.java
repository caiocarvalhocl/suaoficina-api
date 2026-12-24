package com.suaoficina.product;


import java.math.BigDecimal;
import java.time.LocalDateTime;
import lombok.Builder;

@Builder
public record ProductResponse(
        Long id,
        String name,
        String description,
        String barcode,
        Long categoryId,
        String categoryName,
        BigDecimal costPrice,
        BigDecimal salePrice,
        Integer stockQuantity,
        Integer minimumStock,
        String unit,
        Boolean active,
        Boolean lowStock,
        LocalDateTime createdAt,
        String ncm,
        String cest,
        Integer origin,
        String cfop,
        String icmsCode,
        String pisCst,
        String cofinsCst,
        String commercialUnit) {

    public ProductResponse withoutCost() {
        return new ProductResponse(id, name, description, barcode, categoryId, categoryName, null, salePrice,
                stockQuantity, minimumStock, unit, active, lowStock, createdAt,
                ncm, cest, origin, cfop, icmsCode, pisCst, cofinsCst, commercialUnit);
    }

    public static ProductResponse fromEntity(Product product) {
        return ProductResponse.builder()
                .id(product.getId())
                .name(product.getName())
                .description(product.getDescription())
                .barcode(product.getBarcode())
                .categoryId(product.getCategory() != null ? product.getCategory().getId() : null)
                .categoryName(product.getCategory() != null ? product.getCategory().getName() : null)
                .costPrice(product.getCostPrice())
                .salePrice(product.getSalePrice())
                .stockQuantity(product.getStockQuantity())
                .minimumStock(product.getMinimumStock())
                .unit(product.getUnit())
                .active(product.getActive())
                .lowStock(product.isLowStock())
                .createdAt(product.getCreatedAt())
                .ncm(product.getNcm())
                .cest(product.getCest())
                .origin(product.getOrigin())
                .cfop(product.getCfop())
                .icmsCode(product.getIcmsCode())
                .pisCst(product.getPisCst())
                .cofinsCst(product.getCofinsCst())
                .commercialUnit(product.getCommercialUnit())
                .build();
    }
}
