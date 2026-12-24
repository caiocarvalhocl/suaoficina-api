package com.suaoficina.mail;

import java.net.URI;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.env.Environment;
import org.springframework.core.env.Profiles;
import org.springframework.stereotype.Component;

@Component
public class MailConfigurationValidator {
    public MailConfigurationValidator(Environment environment,
            @Value("${app.mail.mode:console}") String mode,
            @Value("${app.frontend-url:}") String frontendUrl) {
        if (!mode.equals("console") && !mode.equals("smtp")) {
            throw new IllegalStateException("APP_MAIL_MODE deve ser smtp ou console.");
        }
        if (mode.equals("console") && environment.acceptsProfiles(Profiles.of("prod"))) {
            throw new IllegalStateException("Modo console de e-mail não permitido no perfil prod.");
        }
        if (mode.equals("smtp")) {
            try {
                URI uri = URI.create(frontendUrl);
                if (!("http".equalsIgnoreCase(uri.getScheme()) || "https".equalsIgnoreCase(uri.getScheme()))
                        || uri.getHost() == null || uri.getUserInfo() != null
                        || uri.getQuery() != null || uri.getFragment() != null
                        || frontendUrl.chars().anyMatch(Character::isWhitespace)) {
                    throw new IllegalArgumentException();
                }
            } catch (IllegalArgumentException ex) {
                throw new IllegalStateException("APP_FRONTEND_URL deve ser uma URL HTTP ou HTTPS válida, sem espaços.");
            }
        }
    }
}
