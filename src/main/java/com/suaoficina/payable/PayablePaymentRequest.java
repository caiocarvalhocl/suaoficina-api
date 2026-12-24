package com.suaoficina.payable;

import com.suaoficina.payment.PaymentMethod;
import jakarta.validation.constraints.*;
import java.math.BigDecimal;
import java.time.LocalDateTime;

public record PayablePaymentRequest(
        LocalDateTime paidAt,
        @DecimalMin("0.01") @Digits(integer = 8, fraction = 2) BigDecimal paidAmount,
        @NotNull(message = "Forma de pagamento é obrigatória") PaymentMethod paymentMethod) {}
