package com.suaoficina.user;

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
import org.junit.jupiter.params.provider.MethodSource;

import java.util.Set;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

class UserUpdateRequestTest {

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
    @DisplayName("name")
    class Name {

        @Test
        @DisplayName("deve bloquear nomes nulos")
        void shouldRejectNullName() {
            Set<ConstraintViolation<UserUpdateRequest>> violations = validator.validate(requestWithName(null));

            assertThat(violations).anyMatch(u -> u.getPropertyPath().toString().equals("name")
                    && u.getMessage().equals("Nome é obrigatório"));
        }

        static Stream<String> namesOutOfRange() {
            return Stream.of("a", "Ab", "aB", " A ", "a".repeat(101));
        }

        static Stream<String> namesInRange() {
            return Stream.of("a".repeat(3), "Bruno", "a".repeat(100));
        }

        @ParameterizedTest
        @MethodSource("namesOutOfRange")
        @DisplayName("deve bloquear nomes com menos de 3 ou mais de 100 caracteres")
        void shouldRejectNameOutOfRange(String name) {
            Set<ConstraintViolation<UserUpdateRequest>> violations = validator.validate(requestWithName(name));

            assertThat(violations).anyMatch(u -> u.getPropertyPath().toString().equals("name")
                    && (u.getMessage().equals("Nome deve ter entre 3 e 100 caracteres")));
        }

        @ParameterizedTest
        @MethodSource("namesInRange")
        @DisplayName("deve aceitar nomes entre 3 e 100 caracteres")
        void shouldAcceptTheNames(String name) {
            Set<ConstraintViolation<UserUpdateRequest>> violations = validator.validate(requestWithName(name));

            assertThat(violations).isEmpty();
        }

        @Test
        @DisplayName("deve remover os espaços do início e do fim do nome")
        void shouldTrimName() {
            assertThat(requestWithName("  Bruno  ").name()).isEqualTo("Bruno");
        }
    }

    private UserUpdateRequest requestWithName(String name) {
        return UserUpdateRequest.builder()
                .name(name)
                .email("test@gmail.com")
                .role(Role.ADMIN)
                .build();
    }
}
