package com.suaoficina.payment;

import jakarta.validation.constraints.Size;
import lombok.Builder;

@Builder(toBuilder = true)
public record PaymentReversalDenialRequest(
        @Size(max = 255, message = "Motivo da negativa deve ter no máximo 255 caracteres") String reason) {

    public PaymentReversalDenialRequest {
        reason = reason == null || reason.isBlank() ? null : reason.trim();
    }
}
