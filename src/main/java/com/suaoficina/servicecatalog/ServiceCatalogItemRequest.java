package com.suaoficina.servicecatalog;

import java.math.BigDecimal;
import jakarta.validation.constraints.*;
import lombok.Builder;

@Builder(toBuilder = true)
public record ServiceCatalogItemRequest(
        @NotBlank(message = "Nome é obrigatório") @Size(max = 120, message = "Nome deve ter no máximo 120 caracteres") String name,
        @Size(max = 255, message = "Descrição deve ter no máximo 255 caracteres") String description,
        @NotNull(message = "Preço padrão é obrigatório") @DecimalMin(value = "0.01", message = "Preço padrão deve ser maior que zero") @Digits(integer = 8, fraction = 2, message = "Valor deve ter no máximo 2 casas decimais") BigDecimal defaultPrice) {
}
