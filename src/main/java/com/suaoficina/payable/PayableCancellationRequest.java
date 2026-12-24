package com.suaoficina.payable;

import jakarta.validation.constraints.Size;

public record PayableCancellationRequest(@Size(max = 500) String reason) {}
