package com.suaoficina.serviceorder;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record ServiceOrderStatusRequest(
        @NotBlank(message = "Campo 'status' é obrigatório") @Size(max = 20) String status) {
}
