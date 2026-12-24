package com.suaoficina.serviceorder;

import jakarta.validation.constraints.*;

import java.math.BigDecimal;
import lombok.Builder;

@Builder(toBuilder = true)
public record ServiceOrderItemRequest(
        @NotNull(message = "Tipo é obrigatório") ServiceOrderItemType type,
        Long productId,
        @Size(max = 255, message = "Descrição deve ter no máximo 255 caracteres") String description,
        @NotNull(message = "Quantidade é obrigatória") @Min(value = 1, message = "Quantidade deve ser no mínimo 1") @Max(value = 1_000_000, message = "Quantidade deve ser no máximo 1.000.000") Integer quantity,
        @DecimalMin(value = "0.01", message = "Preço unitário deve ser maior que zero") @Digits(integer = 8, fraction = 2, message = "Valor deve ter no máximo 2 casas decimais") BigDecimal unitPrice,
        Long serviceCatalogId) {

    public ServiceOrderItemRequest(ServiceOrderItemType type, Long productId, String description, Integer quantity, BigDecimal unitPrice) {
        this(type, productId, description, quantity, unitPrice, null);
    }

    public ServiceOrderItemRequest {
        quantity = quantity == null ? 1 : quantity;
    }
}
