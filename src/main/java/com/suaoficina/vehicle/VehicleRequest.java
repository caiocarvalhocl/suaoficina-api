package com.suaoficina.vehicle;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;
import lombok.Builder;

@Builder(toBuilder = true)
public record VehicleRequest(
        @NotNull(message = "Cliente é obrigatório") Long clientId,
        @NotBlank(message = "Placa é obrigatória") @Size(max = 10, message = "Placa deve ter no máximo 10 caracteres") @Pattern(regexp = "^(?:[A-Z]{3}-?\\d{4}|[A-Z]{3}\\d[A-Z]\\d{2})$", flags = Pattern.Flag.CASE_INSENSITIVE, message = "Formato de placa inválido. Use ABC-1234 ou ABC1D23") String licensePlate,
        @NotBlank(message = "Marca é obrigatória") @Size(max = 50, message = "Marca deve ter no máximo 50 caracteres") String brand,
        @NotBlank(message = "Modelo é obrigatório") @Size(max = 50, message = "Modelo deve ter no máximo 50 caracteres") String model,
        @Size(max = 4, message = "Ano deve ter no máximo 4 caracteres") String year,
        @Size(max = 30, message = "Cor deve ter no máximo 30 caracteres") String color,
        @Size(max = 30, message = "Número do chassi deve ter no máximo 30 caracteres") String chassisNumber,
        @PositiveOrZero(message = "A quilometragem não pode ser negativa") Integer currentMileage,
        @Positive(message = "O intervalo de revisão em meses deve ser maior que zero") Integer revisionIntervalMonths,
        @Positive(message = "O intervalo de revisão em quilômetros deve ser maior que zero") Integer revisionIntervalKm,
        @Size(max = 2000, message = "Observações devem ter no máximo 2000 caracteres") String notes) {

    public VehicleRequest {
        chassisNumber = chassisNumber == null || chassisNumber.isBlank() ? null : chassisNumber;
    }
}
