package com.suaoficina.user;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

import java.util.Locale;
import java.nio.charset.StandardCharsets;
import org.springframework.core.env.Environment;
import org.springframework.core.env.Profiles;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.CommandLineRunner;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
@Slf4j
public class DataInitializer implements CommandLineRunner {
    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final Environment environment;

    @Value("${admin.email:admin@suaoficina.example}")
    private String adminEmail;

    @Value("${admin.password:#{null}}")
    private String adminPassword;

    @Override
    public void run(String... args) {
        adminEmail = adminEmail.trim().toLowerCase(Locale.ROOT);

        if (!environment.acceptsProfiles(Profiles.of("test", "postgres-test"))
                && adminPassword != null && (adminPassword.isBlank() || adminPassword.length() < 10
                || adminPassword.length() > 72 || adminPassword.getBytes(StandardCharsets.UTF_8).length > 72)) {
            throw new IllegalStateException("ADMIN_PASSWORD deve ter entre 10 e 72 caracteres e no máximo 72 bytes.");
        }

        if (userRepository.findByEmail(adminEmail).isPresent()) {
            log.info("Admin user already exists, skipping initialization");
            return;
        }

        if (adminPassword == null || adminPassword.isBlank()) {
            log.warn(
                    "ADMIN_PASSWORD not set. Skipping admin user creation. Set ADMIN_PASSWORD env var to create the initial admin.");
            return;
        }

        User admin = User.builder()
                .name("Administrador")
                .email(adminEmail)
                .role(Role.ADMIN)
                .active(true)
                .build();
        admin.setPasswordHash(passwordEncoder.encode(adminPassword));
        userRepository.save(admin);
        log.info("Admin user created");
    }
}
