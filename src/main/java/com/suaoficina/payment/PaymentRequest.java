package com.suaoficina.payment;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PastOrPresent;
import lombok.Builder;

import java.math.BigDecimal;
import java.time.LocalDateTime;

@Builder(toBuilder = true)
public record PaymentRequest(
        @NotNull(message = "Valor é obrigatório")
        @DecimalMin(value = "0.01", message = "Valor deve ser maior que zero")
        @Digits(integer = 8, fraction = 2, message = "Valor deve ter no máximo 2 casas decimais")
        BigDecimal amount,
        @NotNull(message = "Forma de pagamento é obrigatória") PaymentMethod method,
        @PastOrPresent(message = "A data do pagamento não pode ser futura") LocalDateTime paidAt) {
}
