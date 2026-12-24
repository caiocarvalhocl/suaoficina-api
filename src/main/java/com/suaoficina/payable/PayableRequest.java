package com.suaoficina.payable;

import jakarta.validation.constraints.*;
import java.math.BigDecimal;
import java.time.LocalDate;

public record PayableRequest(
        @NotBlank(message = "Descrição é obrigatória") @Size(max = 160) String description,
        Long supplierId,
        @NotNull(message = "Valor é obrigatório") @DecimalMin("0.01") @Digits(integer = 8, fraction = 2) BigDecimal amount,
        @NotNull(message = "Data de vencimento é obrigatória") LocalDate dueDate,
        @Size(max = 500) String notes,
        @Size(max = 60) String invoiceNumber) {}
