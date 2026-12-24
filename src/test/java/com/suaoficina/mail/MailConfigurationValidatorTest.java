package com.suaoficina.mail;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.mock.env.MockEnvironment;
import static org.assertj.core.api.Assertions.*;

class MailConfigurationValidatorTest {
    @Test
    void allowsConsoleOutsideProduction() {
        assertThatCode(() -> new MailConfigurationValidator(new MockEnvironment(), "console", ""))
                .doesNotThrowAnyException();
    }

    @Test
    void rejectsConsoleInProduction() {
        var environment = new MockEnvironment();
        environment.setActiveProfiles("prod");
        assertThatThrownBy(() -> new MailConfigurationValidator(environment, "console", ""))
                .isInstanceOf(IllegalStateException.class).hasMessageContaining("perfil prod");
    }

    @Test
    void consoleModeFailsContextStartupInProduction() {
        new ApplicationContextRunner()
                .withUserConfiguration(MailConfigurationValidator.class)
                .withPropertyValues("spring.profiles.active=prod", "app.mail.mode=console")
                .run(context -> assertThat(context).hasFailed().getFailure()
                        .hasRootCauseInstanceOf(IllegalStateException.class)
                        .hasRootCauseMessage("Modo console de e-mail não permitido no perfil prod."));
    }

    @Test
    void rejectsUnknownModeAndInvalidFrontendUrls() {
        var environment = new MockEnvironment();
        assertThatThrownBy(() -> new MailConfigurationValidator(environment, "unknown", ""))
                .isInstanceOf(IllegalStateException.class);
        for (String url : new String[]{"ftp://test.com", "https://test.com/a b", "https://test.com/\r\n"}) {
            assertThatThrownBy(() -> new MailConfigurationValidator(environment, "smtp", url))
                    .isInstanceOf(IllegalStateException.class).hasMessageContaining("APP_FRONTEND_URL");
        }
        assertThatCode(() -> new MailConfigurationValidator(environment, "smtp", "https://test.com"))
                .doesNotThrowAnyException();
    }
}
