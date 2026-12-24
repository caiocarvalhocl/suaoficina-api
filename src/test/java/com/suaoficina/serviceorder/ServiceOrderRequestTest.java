package com.suaoficina.serviceorder;

import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validation;
import jakarta.validation.Validator;
import jakarta.validation.ValidatorFactory;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

class ServiceOrderRequestTest {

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

    @ParameterizedTest
    @NullSource
    @ValueSource(ints = { 0, 15000 })
    @DisplayName("deve aceitar quilometragem de entrada vazia, zero ou positiva")
    void shouldAcceptValidMileage(Integer mileage) {
        Set<ConstraintViolation<ServiceOrderRequest>> violations = validator.validate(requestWithMileage(mileage));

        assertThat(violations).isEmpty();
    }

    @Test
    @DisplayName("deve recusar quilometragem de entrada negativa")
    void shouldRejectNegativeMileage() {
        Set<ConstraintViolation<ServiceOrderRequest>> violations = validator.validate(requestWithMileage(-1));

        assertThat(violations).anyMatch(v -> v.getPropertyPath().toString().equals("entryMileage"));
    }

    @Test
    void shouldValidateChecklistLimits() {
        var request = requestWithMileage(0).toBuilder().reportedProblem("a".repeat(1001))
                .accessories("a".repeat(256)).warrantyTerms("a".repeat(1001)).warrantyDays(3651).build();
        assertThat(validator.validate(request)).hasSize(4);
        assertThat(validator.validate(request.toBuilder().reportedProblem("a".repeat(1000))
                .accessories("a".repeat(255)).warrantyTerms("a".repeat(1000)).warrantyDays(3650)
                .fuelLevel(FuelLevel.HALF).build())).isEmpty();
    }

    private ServiceOrderRequest requestWithMileage(Integer entryMileage) {
        return ServiceOrderRequest.builder()
                .clientId(1L)
                .vehicleId(1L)
                .entryMileage(entryMileage)
                .build();
    }
}
