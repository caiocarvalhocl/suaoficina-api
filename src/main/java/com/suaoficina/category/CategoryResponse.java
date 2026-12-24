package com.suaoficina.category;

import java.time.LocalDateTime;
import lombok.Builder;

@Builder
public record CategoryResponse(
        Long id,
        String name,
        String description,
        Boolean active,
        Integer totalProducts,
        LocalDateTime createdAt) {

    public static CategoryResponse fromEntity(Category category) {
        return CategoryResponse.builder()
                .id(category.getId())
                .name(category.getName())
                .description(category.getDescription())
                .active(category.getActive())
                .totalProducts(category.getProducts() != null
                        ? (int) category.getProducts().stream().filter(p -> p.getActive()).count()
                        : 0)
                .createdAt(category.getCreatedAt())
                .build();
    }
}
