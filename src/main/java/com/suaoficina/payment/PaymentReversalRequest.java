package com.suaoficina.payment;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Builder;

@Builder(toBuilder = true)
public record PaymentReversalRequest(
        @NotBlank(message = "Motivo do estorno é obrigatório")
        @Size(max = 255, message = "Motivo do estorno deve ter no máximo 255 caracteres")
        String reason) {

    public PaymentReversalRequest {
        reason = reason == null ? null : reason.trim();
    }
}
