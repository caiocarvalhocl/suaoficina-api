package com.suaoficina.config;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

import static org.assertj.core.api.Assertions.assertThat;

class ProductionSecretsValidatorTest {

    private final ApplicationContextRunner contextRunner = new ApplicationContextRunner()
            .withUserConfiguration(ProductionSecretsValidator.class);

    @ParameterizedTest
    @ValueSource(strings = {"", "dev", "test"})
    void allowsWeakSecretsOutsideProduction(String profile) {
        contextRunner.withPropertyValues("spring.profiles.active=" + profile,
                        "jwt.secret=short", "admin.password=password")
                .run(context -> assertThat(context).hasNotFailed()
                        .doesNotHaveBean(ProductionSecretsValidator.class));
    }

    @Test
    void acceptsMinimumSecretLengthsInProduction() {
        productionContext("a".repeat(32), "abc123!xyz")
                .run(context -> assertThat(context).hasSingleBean(ProductionSecretsValidator.class));
    }

    @Test
    void measuresJwtSecretInUtf8Bytes() {
        productionContext("\u00e9".repeat(16), "abc123!xyz")
                .run(context -> assertThat(context).hasSingleBean(ProductionSecretsValidator.class));

        productionContext("\u00e9".repeat(15) + "a", "abc123!xyz")
                .run(context -> assertThat(context).hasFailed().getFailure()
                        .hasRootCauseInstanceOf(IllegalStateException.class)
                        .hasRootCauseMessage("JWT_SECRET deve ter pelo menos 32 bytes em UTF-8 no perfil prod."));
    }

    @Test
    void rejectsShortJwtSecretInProduction() {
        productionContext("a".repeat(31), "abc123!xyz")
                .run(context -> assertThat(context).hasFailed().getFailure()
                        .hasRootCauseInstanceOf(IllegalStateException.class)
                        .hasRootCauseMessage("JWT_SECRET deve ter pelo menos 32 bytes em UTF-8 no perfil prod."));
    }

    @Test
    void rejectsShortAdminPasswordInProduction() {
        productionContext("a".repeat(32), "abc123!xy")
                .run(context -> assertThat(context).hasFailed().getFailure()
                        .hasRootCauseInstanceOf(IllegalStateException.class)
                        .hasRootCauseMessage("ADMIN_PASSWORD deve ter pelo menos 10 caracteres no perfil prod."));
    }

    @ParameterizedTest
    @ValueSource(strings = {"abcCHANGE_ME123", "abcChangeMe123", "abcPaSsWoRd123"})
    void rejectsForbiddenAdminPasswordTermsInProduction(String password) {
        productionContext("a".repeat(32), password)
                .run(context -> assertThat(context).hasFailed().getFailure()
                        .hasRootCauseInstanceOf(IllegalStateException.class)
                        .hasRootCauseMessage("ADMIN_PASSWORD contém um termo proibido no perfil prod."));
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "invalid-base64", "YWJj"})
    void rejectsInvalidTotpKeyInProduction(String key) {
        contextRunner.withPropertyValues("spring.profiles.active=prod", "jwt.secret=" + "a".repeat(32),
                "admin.password=abc123!xyz", "TOTP_ENCRYPTION_KEY=" + key)
                .run(context -> assertThat(context).hasFailed().getFailure()
                        .hasRootCauseInstanceOf(IllegalStateException.class)
                        .hasRootCauseMessage("TOTP_ENCRYPTION_KEY deve conter 32 bytes em Base64."));
    }

    private ApplicationContextRunner productionContext(String secret, String password) {
        return contextRunner.withPropertyValues("spring.profiles.active=prod", "jwt.secret=" + secret,
                "admin.password=" + password, "TOTP_ENCRYPTION_KEY=MDEyMzQ1Njc4OWFiY2RlZjAxMjM0NTY3ODlhYmNkZWY=");
    }
}
