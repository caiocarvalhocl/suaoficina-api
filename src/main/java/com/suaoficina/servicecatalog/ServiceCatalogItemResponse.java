package com.suaoficina.servicecatalog;

import java.time.LocalDateTime;
import java.math.BigDecimal;

public record ServiceCatalogItemResponse(Long id, String name, String description, BigDecimal defaultPrice,
        Boolean active, LocalDateTime createdAt, LocalDateTime updatedAt) {

    public static ServiceCatalogItemResponse fromEntity(ServiceCatalogItem entity) {
        return new ServiceCatalogItemResponse(entity.getId(), entity.getName(), entity.getDescription(), entity.getDefaultPrice(),
                entity.getActive(), entity.getCreatedAt(), entity.getUpdatedAt());
    }
}
