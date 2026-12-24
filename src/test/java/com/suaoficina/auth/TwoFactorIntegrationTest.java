package com.suaoficina.auth;

import com.suaoficina.IntegrationTest;
import com.suaoficina.user.Role;
import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.http.MediaType;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.ResultActions;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.util.Map;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@Import(TwoFactorIntegrationTest.FixedClock.class)
@ExtendWith(OutputCaptureExtension.class)
class TwoFactorIntegrationTest extends IntegrationTest {
    private static final Instant NOW = Instant.parse("2026-06-01T12:00:00Z");

    @Autowired
    private Totp totp;

    @Autowired
    private TotpEncryption encryption;

    @TestConfiguration
    static class FixedClock {
        @Bean
        @Primary
        Clock fixedClock() {
            return Clock.fixed(NOW, ZoneId.of("America/Sao_Paulo"));
        }
    }

    @Test
    void enrollLoginReplayAndDisable(CapturedOutput output) throws Exception {
        Enrollment enrollment = enroll(admin);
        String token = challenge("192.0.2.101");
        String code = totp.generateCode(enrollment.secret(), NOW.getEpochSecond() / 30);
        complete(token, code, "192.0.2.101").andExpect(status().isOk())
                .andExpect(jsonPath("$.token").isString())
                .andExpect(jsonPath("$.refreshToken").doesNotExist())
                .andExpect(cookie().httpOnly("suaoficina_refresh", true))
                .andExpect(cookie().maxAge("suaoficina_refresh", 604800))
                .andExpect(jsonPath("$.user.twoFactorEnabled").value(true))
                .andExpect(jsonPath("$.user.totpSecretEncrypted").doesNotExist());
        complete(token, code, "192.0.2.101").andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.message").value("Código inválido"));
        mockMvc.perform(get("/users/me").header("Authorization", "Bearer " + token))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(authorized(post("/auth/2fa/setup"))).andExpect(status().isConflict());
        mockMvc.perform(authorized(get("/users/me"))).andExpect(status().isOk())
                .andExpect(jsonPath("$.twoFactorEnabled").value(true))
                .andExpect(jsonPath("$.totpSecretEncrypted").doesNotExist());
        mockMvc.perform(authorized(post("/auth/2fa/disable")).contentType(MediaType.APPLICATION_JSON)
                .content(json(Map.of("password", "wrong", "code", enrollment.recovery().get(0).asText()))))
                .andExpect(status().isBadRequest());
        mockMvc.perform(authorized(post("/auth/2fa/disable")).contentType(MediaType.APPLICATION_JSON)
                .content(json(Map.of("password", PASSWORD, "code", enrollment.recovery().get(0).asText()))))
                .andExpect(status().isNoContent());
        assertThat(userRepository.findById(admin.getId()).orElseThrow().getTotpSecretEncrypted()).isNull();
        assertThat(recoveryCodes.findByUserIdAndUsedAtIsNull(admin.getId())).isEmpty();
        mockMvc.perform(authorized(get("/users/me"))).andExpect(status().isUnauthorized());
        assertThat(auditEvents.findTypes()).contains("TWO_FACTOR_SETUP_STARTED", "TWO_FACTOR_ENABLED",
                "TWO_FACTOR_LOGIN_SUCCESS", "TWO_FACTOR_LOGIN_FAILED", "TWO_FACTOR_DISABLED", "TWO_FACTOR_RECOVERY_CODE_USED");
        assertThat(output.getAll()).doesNotContain(enrollment.secret(), token);
        for (JsonNode recovery : enrollment.recovery()) {
            assertThat(output.getAll()).doesNotContain(recovery.asText());
        }
    }

    @Test
    void recoveryCodesAreSingleUseAndCaseInsensitive() throws Exception {
        Enrollment enrollment = enroll(admin);
        String recovery = enrollment.recovery().get(0).asText().replace("-", "").toLowerCase(java.util.Locale.ROOT);
        String challenge = challenge("192.0.2.102");
        complete(challenge, recovery, "192.0.2.102").andExpect(status().isOk());
        complete(challenge, recovery, "192.0.2.102").andExpect(status().isUnauthorized());
        assertThat(recoveryCodes.findByUserIdAndUsedAtIsNull(admin.getId())).hasSize(9);
    }

    @Test
    void refusesExpiredChallengeAndLimitsSecondFactorAttempts() throws Exception {
        enroll(admin);
        JwtService expiredJwt = new JwtService(Clock.fixed(NOW.minusSeconds(301), ZoneId.of("UTC")));
        ReflectionTestUtils.setField(expiredJwt, "secretKey", "dGVzdC1zZWNyZXQtZm9yLWgyLWludGVncmF0aW9uLXRlc3Rz");
        complete(expiredJwt.generateChallengeToken(admin), "000000", "192.0.2.103")
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.message").value("Desafio de login inválido ou expirado"));
        String challenge = challenge("192.0.2.104");
        for (int i = 0; i < 5; i++) {
            complete(challenge, "wrong", "192.0.2.104").andExpect(status().isUnauthorized());
        }
        complete(challenge, "wrong", "192.0.2.104").andExpect(status().isTooManyRequests())
                .andExpect(header().exists("Retry-After"));
        login("192.0.2.104").andExpect(status().isTooManyRequests());
    }

    @Test
    void resetRequiresAnotherAdminAndRevokesSessions() throws Exception {
        enroll(admin);
        var other = createUser("other-admin@test.com", Role.ADMIN);
        mockMvc.perform(authorized(post("/users/{id}/2fa/reset", admin.getId())))
                .andExpect(status().isBadRequest());
        mockMvc.perform(post("/users/{id}/2fa/reset", admin.getId()).header("Authorization", bearer(other)))
                .andExpect(status().isNoContent());
        mockMvc.perform(post("/users/{id}/2fa/reset", admin.getId()).header("Authorization", bearer(other)))
                .andExpect(status().isConflict());
        mockMvc.perform(authorized(get("/users/me"))).andExpect(status().isUnauthorized());
        assertThat(auditEvents.findTypes()).contains("TWO_FACTOR_RESET");
    }

    @Test
    void restrictsManagementToAdminsAndDeletesRecoveryCodes() throws Exception {
        var operator = createUser("operator@test.com", Role.OPERADOR);
        var mechanic = createUser("mechanic@test.com", Role.MECANICO);
        for (var user : java.util.List.of(operator, mechanic)) {
            for (String path : java.util.List.of("/auth/2fa/setup", "/auth/2fa/enable", "/auth/2fa/disable",
                    "/users/" + admin.getId() + "/2fa/reset")) {
                mockMvc.perform(post(path).header("Authorization", bearer(user)).contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("code", "123456", "password", PASSWORD))))
                        .andExpect(status().isForbidden());
            }
        }
        var other = createUser("delete-admin@test.com", Role.ADMIN);
        enroll(other);
        mockMvc.perform(authorized(delete("/users/{id}", other.getId()))).andExpect(status().isNoContent());
        assertThat(recoveryCodes.findByUserIdAndUsedAtIsNull(other.getId())).isEmpty();
    }

    @Test
    void challengeCannotCompleteAfterSessionRevocationOrDeactivation() throws Exception {
        Enrollment enrollment = enroll(admin);
        String token = challenge("192.0.2.105");
        var user = userRepository.findById(admin.getId()).orElseThrow();
        user.revokeTokens();
        userRepository.save(user);
        complete(token, enrollment.recovery().get(0).asText(), "192.0.2.105")
                .andExpect(status().isUnauthorized());
        String second = challenge("192.0.2.106");
        user.setActive(false);
        userRepository.save(user);
        complete(second, enrollment.recovery().get(0).asText(), "192.0.2.106")
                .andExpect(status().isUnauthorized());
    }

    @Test
    void passwordChangeRequirementSurvivesSecondFactor() throws Exception {
        Enrollment enrollment = enroll(admin);
        var user = userRepository.findById(admin.getId()).orElseThrow();
        user.setMustChangePassword(true);
        userRepository.save(user);
        complete(challenge("192.0.2.107"), enrollment.recovery().get(0).asText(), "192.0.2.107")
                .andExpect(status().isOk()).andExpect(jsonPath("$.mustChangePassword").value(true));
    }

    private Enrollment enroll(com.suaoficina.user.User user) throws Exception {
        String authorization = bearer(user);
        var setup = mockMvc.perform(post("/auth/2fa/setup").header("Authorization", authorization))
                .andExpect(status().isOk()).andExpect(jsonPath("$.otpauthUri").isString()).andReturn();
        String secret = objectMapper.readTree(setup.getResponse().getContentAsString()).get("secret").asText();
        var stored = userRepository.findById(user.getId()).orElseThrow();
        assertThat(stored.isTotpEnabled()).isFalse();
        assertThat(stored.getTotpSecretEncrypted()).isNotEqualTo(secret);
        assertThat(encryption.decrypt(stored.getTotpSecretEncrypted())).isEqualTo(secret);
        mockMvc.perform(post("/auth/2fa/enable").header("Authorization", authorization)
                .contentType(MediaType.APPLICATION_JSON).content(json(Map.of("code", "wrong"))))
                .andExpect(status().isBadRequest());
        String code = totp.generateCode(secret, NOW.getEpochSecond() / 30 - 1);
        var enabled = mockMvc.perform(post("/auth/2fa/enable").header("Authorization", authorization)
                .contentType(MediaType.APPLICATION_JSON).content(json(Map.of("code", code))))
                .andExpect(status().isOk()).andExpect(jsonPath("$.secret").doesNotExist()).andReturn();
        JsonNode codes = objectMapper.readTree(enabled.getResponse().getContentAsString()).get("recoveryCodes");
        assertThat(codes.size()).isEqualTo(10);
        assertThat(recoveryCodes.findByUserIdAndUsedAtIsNull(user.getId())).hasSize(10);
        return new Enrollment(secret, codes);
    }

    private String challenge(String ip) throws Exception {
        var result = login(ip).andExpect(status().isOk())
                .andExpect(jsonPath("$.twoFactorRequired").value(true))
                .andExpect(jsonPath("$.token").doesNotExist())
                .andExpect(jsonPath("$.refreshToken").doesNotExist())
                .andExpect(cookie().doesNotExist("suaoficina_refresh")).andReturn();
        return objectMapper.readTree(result.getResponse().getContentAsString()).get("challengeToken").asText();
    }

    private ResultActions login(String ip) throws Exception {
        return mockMvc.perform(post("/auth/login").with(request -> {
            request.setRemoteAddr(ip);
            return request;
        }).contentType(MediaType.APPLICATION_JSON).content(json(Map.of("email", admin.getEmail(), "password", PASSWORD))));
    }

    private ResultActions complete(String token, String code, String ip) throws Exception {
        return mockMvc.perform(post("/auth/login/2fa").with(request -> {
            request.setRemoteAddr(ip);
            return request;
        }).contentType(MediaType.APPLICATION_JSON).content(json(Map.of("challengeToken", token, "code", code))));
    }

    private String json(Object value) throws Exception {
        return objectMapper.writeValueAsString(value);
    }

    private record Enrollment(String secret, JsonNode recovery) {
    }
}
