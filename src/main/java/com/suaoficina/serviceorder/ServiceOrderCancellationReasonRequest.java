package com.suaoficina.serviceorder;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Builder;

@Builder(toBuilder = true)
public record ServiceOrderCancellationReasonRequest(
        @NotBlank(message = "Motivo do cancelamento é obrigatório")
        @Size(max = 255, message = "Motivo do cancelamento deve ter no máximo 255 caracteres") String reason) {

    public ServiceOrderCancellationReasonRequest {
        reason = reason == null ? null : reason.trim();
    }
}
