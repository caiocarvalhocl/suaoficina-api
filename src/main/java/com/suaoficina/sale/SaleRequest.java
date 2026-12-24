package com.suaoficina.sale;

import com.suaoficina.payment.PaymentMethod;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.math.BigDecimal;
import java.util.List;

public record SaleRequest(
        Long clientId,
        @Size(max = 120) String customerName,
        @DecimalMin("0") @Digits(integer = 17, fraction = 2) BigDecimal discountAmount,
        @Size(max = 500) String notes,
        @NotEmpty List<@NotNull @Valid Item> items,
        @NotEmpty @Size(max = 5) List<@NotNull @Valid Payment> payments) {

    public record Item(@NotNull Long productId, @NotNull @Min(1) @Max(1000000) Integer quantity) {}

    public record Payment(@NotNull PaymentMethod method,
            @NotNull @DecimalMin("0.01") @Digits(integer = 17, fraction = 2) BigDecimal amount) {}
}
