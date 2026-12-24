package com.suaoficina.sale;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record SaleCancellationRequest(@NotBlank @Size(min = 3, max = 255) String reason) {}
