package com.suaoficina.product;

import jakarta.validation.constraints.*;
import lombok.Builder;
import java.math.BigDecimal;

@Builder(toBuilder = true)
public record StockMovementRequest(
        @NotNull(message = "Tipo de movimentação é obrigatório") MovementType type,
        @NotNull(message = "Quantidade é obrigatória") @Min(value = 0, message = "Quantidade deve ser maior ou igual a zero") @Max(value = 1_000_000, message = "Quantidade deve ser no máximo 1.000.000") Integer quantity,
        @Size(max = 255, message = "Motivo deve ter no máximo 255 caracteres") String reason,
        Long supplierId,
        @DecimalMin(value = "0.01", message = "Custo unitário deve ser maior que zero") @Digits(integer = 8, fraction = 2, message = "Valor deve ter no máximo 2 casas decimais") BigDecimal unitCost,
        @Size(max = 60, message = "Documento de compra deve ter no máximo 60 caracteres") String invoiceNumber) {

    public StockMovementRequest(MovementType type, Integer quantity, String reason) {
        this(type, quantity, reason, null, null, null);
    }
}
