package com.suaoficina.user;

import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validation;
import jakarta.validation.Validator;
import jakarta.validation.ValidatorFactory;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

class UserRequestTest {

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

    @Test
    @DisplayName("deve recusar nome que só atinge o mínimo com espaços")
    void shouldRejectNamePaddedToMinimumLength() {
        Set<ConstraintViolation<UserRequest>> violations = validator.validate(requestWithName(" A "));

        assertThat(violations).anyMatch(v -> v.getPropertyPath().toString().equals("name")
                && v.getMessage().equals("Nome deve ter entre 3 e 100 caracteres"));
    }

    @Test
    @DisplayName("deve remover os espaços do início e do fim do nome")
    void shouldTrimName() {
        assertThat(requestWithName("  Bruno  ").name()).isEqualTo("Bruno");
    }

    @Test
    void shouldValidateCommissionPercent() {
        var request = requestWithName("Bruno").toBuilder().role(Role.MECANICO);
        assertThat(validator.validate(request.commissionPercent(new java.math.BigDecimal("100.00")).build())).isEmpty();
        assertThat(validator.validate(request.commissionPercent(new java.math.BigDecimal("100.01")).build())).isNotEmpty();
        assertThat(validator.validate(request.commissionPercent(new java.math.BigDecimal("-0.01")).build())).isNotEmpty();
        assertThat(validator.validate(request.commissionPercent(new java.math.BigDecimal("10.001")).build())).isNotEmpty();
    }

    private UserRequest requestWithName(String name) {
        return UserRequest.builder()
                .name(name)
                .email("test@gmail.com")
                .role(Role.ADMIN)
                .build();
    }
}
