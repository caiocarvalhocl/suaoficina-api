package com.suaoficina.serviceorder;

import jakarta.validation.constraints.Size;
import lombok.Builder;

@Builder(toBuilder = true)
public record ServiceOrderCancellationDenialRequest(
        @Size(max = 255, message = "Motivo da negativa deve ter no máximo 255 caracteres") String reason) {

    public ServiceOrderCancellationDenialRequest {
        reason = reason == null || reason.isBlank() ? null : reason.trim();
    }
}
