package com.suaoficina.serviceorder;

import jakarta.validation.constraints.Size;
import lombok.Builder;

@Builder(toBuilder = true)
public record ServiceOrderRejectionRequest(
        @Size(max = 255, message = "Motivo da recusa deve ter no máximo 255 caracteres") String reason) {

    public ServiceOrderRejectionRequest {
        reason = reason == null || reason.isBlank() ? null : reason.trim();
    }
}
