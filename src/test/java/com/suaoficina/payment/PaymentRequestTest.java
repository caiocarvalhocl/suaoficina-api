package com.suaoficina.payment;

import jakarta.validation.Validation;
import jakarta.validation.Validator;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

import java.math.BigDecimal;
import java.time.LocalDateTime;

import static org.assertj.core.api.Assertions.assertThat;

class PaymentRequestTest {

    private final Validator validator = Validation.buildDefaultValidatorFactory().getValidator();

    @Test
    @DisplayName("deve aceitar pagamento válido sem data")
    void shouldAcceptValidPaymentWithoutDate() {
        assertThat(validator.validate(request("10.00", PaymentMethod.PIX, null))).isEmpty();
    }

    @ParameterizedTest
    @ValueSource(strings = { "0", "0.00", "-5.00" })
    @DisplayName("não deve aceitar valor zero ou negativo")
    void shouldRejectNonPositiveAmount(String amount) {
        assertThat(validator.validate(request(amount, PaymentMethod.CASH, null)))
                .extracting(violation -> violation.getMessage())
                .containsExactly("Valor deve ser maior que zero");
    }

    @Test
    @DisplayName("não deve aceitar valor com mais de duas casas decimais")
    void shouldRejectMoreThanTwoDecimals() {
        assertThat(validator.validate(request("10.005", PaymentMethod.CASH, null)))
                .extracting(violation -> violation.getMessage())
                .containsExactly("Valor deve ter no máximo 2 casas decimais");
    }

    @Test
    void shouldRejectMoreThanEightIntegerDigits() {
        assertThat(validator.validate(request("100000000", PaymentMethod.PIX, null)))
                .anyMatch(violation -> violation.getPropertyPath().toString().equals("amount"));
        assertThat(validator.validate(request("99999999.99", PaymentMethod.PIX, null))).isEmpty();
    }

    @Test
    @DisplayName("deve exigir valor e forma de pagamento")
    void shouldRequireAmountAndMethod() {
        assertThat(validator.validate(PaymentRequest.builder().build()))
                .extracting(violation -> violation.getMessage())
                .containsExactlyInAnyOrder("Valor é obrigatório", "Forma de pagamento é obrigatória");
    }

    @Test
    @DisplayName("não deve aceitar data de pagamento futura")
    void shouldRejectFutureDate() {
        assertThat(validator.validate(request("10.00", PaymentMethod.CARD, LocalDateTime.now().plusDays(1))))
                .extracting(violation -> violation.getMessage())
                .containsExactly("A data do pagamento não pode ser futura");
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = { "   " })
    @DisplayName("deve exigir o motivo do estorno")
    void shouldRequireReversalReason(String reason) {
        assertThat(validator.validate(new PaymentReversalRequest(reason)))
                .extracting(violation -> violation.getMessage())
                .containsExactly("Motivo do estorno é obrigatório");
    }

    @Test
    @DisplayName("não deve aceitar motivo do estorno com mais de 255 caracteres")
    void shouldRejectTooLongReversalReason() {
        assertThat(validator.validate(new PaymentReversalRequest("a".repeat(256))))
                .extracting(violation -> violation.getMessage())
                .containsExactly("Motivo do estorno deve ter no máximo 255 caracteres");
    }

    @Test
    void shouldValidatePaymentDateAgainstConfiguredClock() {
        var clock = java.time.Clock.fixed(java.time.Instant.parse("2026-01-10T12:00:00Z"), java.time.ZoneOffset.UTC);
        var configuration = Validation.byDefaultProvider().configure();
        new com.suaoficina.config.ClockConfig().validationClock(clock).customize(configuration);
        try (var factory = configuration.buildValidatorFactory()) {
            LocalDateTime now = LocalDateTime.now(clock);
            assertThat(factory.getValidator().validate(request("1.00", PaymentMethod.PIX, now))).isEmpty();
            assertThat(factory.getValidator().validate(request("1.00", PaymentMethod.PIX, now.plusSeconds(1))))
                    .anyMatch(v -> v.getPropertyPath().toString().equals("paidAt"));
        }
    }

    private PaymentRequest request(String amount, PaymentMethod method, LocalDateTime paidAt) {
        return PaymentRequest.builder().amount(new BigDecimal(amount)).method(method).paidAt(paidAt).build();
    }
}
