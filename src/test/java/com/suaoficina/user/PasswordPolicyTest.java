package com.suaoficina.user;

import com.suaoficina.auth.LoginRequest;
import com.suaoficina.auth.ResetPasswordRequest;
import jakarta.validation.Validation;
import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.assertThat;

class PasswordPolicyTest {
    @Test
    void newPasswordDtosSharePolicy() {
        try (var factory = Validation.buildDefaultValidatorFactory()) {
            var validator = factory.getValidator();
            for (String password : new String[]{" ".repeat(10), "123456789", "x".repeat(73), "\u00e9".repeat(37)}) {
                assertThat(validator.validate(new ChangePasswordRequest(password))).isNotEmpty();
                assertThat(validator.validate(new ChangeMyPasswordRequest("old", password))).isNotEmpty();
                assertThat(validator.validate(new ResetPasswordRequest("token", password))).isNotEmpty();
            }
            for (String password : new String[]{"1234567890", "x".repeat(72)}) {
                assertThat(validator.validate(new ChangePasswordRequest(password))).isEmpty();
                assertThat(validator.validate(new ChangeMyPasswordRequest("old", password))).isEmpty();
                assertThat(validator.validate(new ResetPasswordRequest("token", password))).isEmpty();
            }
            assertThat(validator.validate(new LoginRequest("user@test.com", "old"))).isEmpty();
            assertThat(validator.validate(new LoginRequest("user@test.com", " "))).isNotEmpty();
            assertThat(validator.validate(new LoginRequest("user@test.com", "x".repeat(129)))).isNotEmpty();
        }
    }
}
