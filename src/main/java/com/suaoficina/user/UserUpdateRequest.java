package com.suaoficina.user;

import java.util.Locale;
import java.math.BigDecimal;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.Digits;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Builder;

@Builder(toBuilder = true)
public record UserUpdateRequest(
        @NotBlank(message = "Nome é obrigatório") @Size(min = 3, max = 100, message = "Nome deve ter entre 3 e 100 caracteres") String name,
        @NotBlank(message = "E-mail é obrigatório") @Email(message = "E-mail inválido") @Size(max = 150, message = "E-mail deve ter no máximo 150 caracteres") String email,
        Role role,
        Boolean canReversePayments,
        @DecimalMin(value = "0.00", message = "Comissão deve ser maior ou igual a zero") @DecimalMax(value = "100.00", message = "Comissão deve ser menor ou igual a 100") @Digits(integer = 3, fraction = 2, message = "Comissão deve ter no máximo 2 casas decimais") BigDecimal commissionPercent) {

    public UserUpdateRequest {
        email = email == null ? null : email.toLowerCase(Locale.ROOT).trim();
        name = name == null ? null : name.trim();
    }
}
