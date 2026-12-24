package com.suaoficina.vehicle;

import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validation;
import jakarta.validation.Validator;
import jakarta.validation.ValidatorFactory;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

class VehicleRequestTest {

    private static ValidatorFactory validatorFactory;
    private static Validator validator;

    @BeforeAll
    static void setUpValidator() {
        validatorFactory = Validation.buildDefaultValidatorFactory();
        validator = validatorFactory.getValidator();
    }

    @AfterAll
    static void closeValidator() {
        validatorFactory.close();
    }

    @Nested
    @DisplayName("licensePlate")
    class LicensePlate {

        @ParameterizedTest
        @ValueSource(strings = { "ABC-1234", "ABC1234", "ABC1D23" })
        @DisplayName("deve aceitar o formato antigo, com ou sem hífen, e o Mercosul")
        void shouldAcceptValidPlates(String plate) {
            Set<ConstraintViolation<VehicleRequest>> violations = validator.validate(requestWithPlate(plate));

            assertThat(violations).isEmpty();
        }

        @ParameterizedTest
        @ValueSource(strings = { "abc-1234", "abc1d23" })
        @DisplayName("deve aceitar placa em minúsculas")
        void shouldAcceptLowercasePlates(String plate) {
            Set<ConstraintViolation<VehicleRequest>> violations = validator.validate(requestWithPlate(plate));

            assertThat(violations).isEmpty();
        }

        @ParameterizedTest
        @ValueSource(strings = { "ABCD123", "AB-1234", "1234-ABC", "ABC12345", "ABC-123", "" })
        @DisplayName("deve recusar placa mal formada")
        void shouldRejectInvalidPlates(String plate) {
            Set<ConstraintViolation<VehicleRequest>> violations = validator.validate(requestWithPlate(plate));

            assertThat(violations).isNotEmpty();
        }

        @Test
        @DisplayName("deve informar a mensagem de placa inválida")
        void shouldReportExpectedMessage() {
            Set<ConstraintViolation<VehicleRequest>> violations = validator.validate(requestWithPlate("ABCD123"));

            assertThat(violations).anyMatch(v -> v.getPropertyPath().toString().equals("licensePlate")
                    && v.getMessage().equals("Formato de placa inválido. Use ABC-1234 ou ABC1D23"));
        }
    }

    @Nested
    @DisplayName("currentMileage")
    class CurrentMileage {

        @ParameterizedTest
        @NullSource
        @ValueSource(ints = { 0, 15000 })
        @DisplayName("deve aceitar quilometragem vazia, zero ou positiva")
        void shouldAcceptValidMileage(Integer mileage) {
            VehicleRequest request = requestWithPlate("ABC1234").toBuilder().currentMileage(mileage).build();

            assertThat(validator.validate(request)).isEmpty();
        }

        @Test
        @DisplayName("deve recusar quilometragem negativa")
        void shouldRejectNegativeMileage() {
            VehicleRequest request = requestWithPlate("ABC1234").toBuilder().currentMileage(-1).build();

            assertThat(validator.validate(request))
                    .anyMatch(v -> v.getPropertyPath().toString().equals("currentMileage"));
        }
    }

    @Nested
    @DisplayName("revision intervals")
    class RevisionIntervals {

        @ParameterizedTest
        @NullSource
        @ValueSource(ints = { 1, 6, 5000 })
        @DisplayName("deve aceitar intervalos vazios ou positivos")
        void shouldAcceptEmptyOrPositiveIntervals(Integer interval) {
            VehicleRequest request = requestWithPlate("ABC1234").toBuilder()
                    .revisionIntervalMonths(interval)
                    .revisionIntervalKm(interval)
                    .build();

            assertThat(validator.validate(request)).isEmpty();
        }

        @ParameterizedTest
        @ValueSource(ints = { 0, -1 })
        @DisplayName("deve recusar intervalo em meses zero ou negativo")
        void shouldRejectNonPositiveMonthsInterval(int interval) {
            VehicleRequest request = requestWithPlate("ABC1234").toBuilder().revisionIntervalMonths(interval).build();

            assertThat(validator.validate(request)).anyMatch(
                    v -> v.getPropertyPath().toString().equals("revisionIntervalMonths")
                            && v.getMessage().equals("O intervalo de revisão em meses deve ser maior que zero"));
        }

        @ParameterizedTest
        @ValueSource(ints = { 0, -1 })
        @DisplayName("deve recusar intervalo em quilômetros zero ou negativo")
        void shouldRejectNonPositiveKmInterval(int interval) {
            VehicleRequest request = requestWithPlate("ABC1234").toBuilder().revisionIntervalKm(interval).build();

            assertThat(validator.validate(request)).anyMatch(
                    v -> v.getPropertyPath().toString().equals("revisionIntervalKm")
                            && v.getMessage().equals("O intervalo de revisão em quilômetros deve ser maior que zero"));
        }
    }

    private VehicleRequest requestWithPlate(String licensePlate) {
        return VehicleRequest.builder()
                .clientId(1L)
                .licensePlate(licensePlate)
                .brand("Honda")
                .model("CG 160")
                .build();
    }
}
