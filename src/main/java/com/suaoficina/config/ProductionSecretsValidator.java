package com.suaoficina.config;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;
import java.util.Locale;

@Component
@Profile("prod")
public class ProductionSecretsValidator {

    public ProductionSecretsValidator(@Value("${jwt.secret}") String jwtSecret,
            @Value("${admin.password}") String adminPassword,
            @Value("${TOTP_ENCRYPTION_KEY:}") String totpKey) {
        if (jwtSecret.getBytes(StandardCharsets.UTF_8).length < 32) {
            throw new IllegalStateException("JWT_SECRET deve ter pelo menos 32 bytes em UTF-8 no perfil prod.");
        }

        if (adminPassword.codePointCount(0, adminPassword.length()) < 10) {
            throw new IllegalStateException("ADMIN_PASSWORD deve ter pelo menos 10 caracteres no perfil prod.");
        }

        com.suaoficina.auth.TotpEncryption.decodeKey(totpKey);

        String normalizedPassword = adminPassword.toLowerCase(Locale.ROOT);
        if (normalizedPassword.contains("change_me") || normalizedPassword.contains("changeme")
                || normalizedPassword.contains("password")) {
            throw new IllegalStateException("ADMIN_PASSWORD contém um termo proibido no perfil prod.");
        }
    }
}
