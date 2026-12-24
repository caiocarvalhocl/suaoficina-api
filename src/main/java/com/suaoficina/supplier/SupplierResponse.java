package com.suaoficina.supplier;

import java.time.LocalDateTime;

public record SupplierResponse(Long id, String name, String document, String phone, String email, String notes,
        Boolean active, LocalDateTime createdAt, LocalDateTime updatedAt) {

    public static SupplierResponse fromEntity(Supplier entity) {
        return new SupplierResponse(entity.getId(), entity.getName(), entity.getDocument(), entity.getPhone(), entity.getEmail(), entity.getNotes(),
                entity.getActive(), entity.getCreatedAt(), entity.getUpdatedAt());
    }
}
