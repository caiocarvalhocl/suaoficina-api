package com.suaoficina.serviceorder;

import jakarta.validation.Valid;
import jakarta.validation.constraints.*;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import lombok.Builder;

@Builder(toBuilder = true)
public record ServiceOrderRequest(
        @NotNull(message = "Cliente é obrigatório") Long clientId,
        @NotNull(message = "Veículo é obrigatório") Long vehicleId,
        Long responsibleId,
        @PositiveOrZero(message = "A quilometragem não pode ser negativa") Integer entryMileage,
        @Size(max = 2000, message = "Observações devem ter no máximo 2000 caracteres") String notes,
        @DecimalMin(value = "0.00", message = "Desconto deve ser positivo") @Digits(integer = 8, fraction = 2, message = "Valor deve ter no máximo 2 casas decimais") BigDecimal discountAmount,
        @Size(max = 1000, message = "Defeito relatado deve ter no máximo 1000 caracteres") String reportedProblem,
        FuelLevel fuelLevel,
        @Size(max = 255, message = "Acessórios devem ter no máximo 255 caracteres") String accessories,
        LocalDateTime expectedDeliveryAt,
        @Min(value = 0, message = "Garantia deve ter no mínimo 0 dias") @Max(value = 3650, message = "Garantia deve ter no máximo 3650 dias") Integer warrantyDays,
        @Size(max = 1000, message = "Termos de garantia devem ter no máximo 1000 caracteres") String warrantyTerms,
        @Valid List<ServiceOrderItemRequest> items) {

    public ServiceOrderRequest {
        discountAmount = discountAmount == null ? BigDecimal.ZERO : discountAmount;
        items = items == null ? new ArrayList<>() : items;
    }
}
