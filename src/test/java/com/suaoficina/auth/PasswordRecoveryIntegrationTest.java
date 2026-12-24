package com.suaoficina.auth;

import com.suaoficina.IntegrationTest;
import com.suaoficina.mail.EmailSender;
import com.suaoficina.user.Role;
import com.suaoficina.user.User;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.Map;
import java.util.regex.Pattern;
import java.security.MessageDigest;
import java.nio.charset.StandardCharsets;
import java.util.HexFormat;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@org.springframework.context.annotation.Import(PasswordRecoveryIntegrationTest.SynchronousTestExecution.class)
@ExtendWith(OutputCaptureExtension.class)
class PasswordRecoveryIntegrationTest extends IntegrationTest {
    @org.springframework.boot.test.context.TestConfiguration
    static class SynchronousTestExecution {
        @org.springframework.context.annotation.Bean
        @org.springframework.context.annotation.Primary
        org.springframework.core.task.TaskExecutor taskExecutor() {
            return new org.springframework.core.task.SyncTaskExecutor();
        }
    }

    @MockitoBean
    private EmailSender sender;

    @Autowired
    private Clock clock;

    @Autowired
    private PasswordRecoveryService recovery;

    @Test
    void createAndChangeTemporaryPassword(CapturedOutput output) throws Exception {
        String email = "new-user@test.com";
        String response = create(email).andExpect(status().isCreated())
                .andExpect(jsonPath("$.emailSent").value(true))
                .andReturn().getResponse().getContentAsString();
        String password = captureSecret(email, "Senha temporária: ([A-Za-z2-9]{12})");
        User user = userRepository.findByEmail(email).orElseThrow();
        assertThat(user.isMustChangePassword()).isTrue();
        assertThat(user.getPasswordExpiresAt()).isBetween(LocalDateTime.now(clock).plusHours(71),
                LocalDateTime.now(clock).plusHours(72).plusMinutes(1));
        assertThat(user.getPasswordHash()).isNotEqualTo(password);
        assertThat(passwordEncoder.matches(password, user.getPasswordHash())).isTrue();
        assertThat(response).doesNotContain(password);
        assertThat(output.getAll()).doesNotContain(password);
        login(email, password).andExpect(status().isOk()).andExpect(jsonPath("$.mustChangePassword").value(true));
        mockMvc.perform(get("/clients").header("Authorization", bearer(user)))
                .andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("PASSWORD_CHANGE_REQUIRED"));
        mockMvc.perform(get("/users/me").header("Authorization", bearer(user))).andExpect(status().isOk());
        mockMvc.perform(patch("/users/me/password").header("Authorization", bearer(user))
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(Map.of("currentPassword", password, "newPassword", password))))
                .andExpect(status().isBadRequest());
        mockMvc.perform(patch("/users/me/password").header("Authorization", bearer(user))
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(Map.of("currentPassword", password, "newPassword", "newPassword123"))))
                .andExpect(status().isOk()).andExpect(jsonPath("$.mustChangePassword").value(false));
        User changed = userRepository.findById(user.getId()).orElseThrow();
        assertThat(changed.isMustChangePassword()).isFalse();
        assertThat(changed.getPasswordExpiresAt()).isNull();
        assertThat(changed.getTokenVersion()).isEqualTo(1);
    }

    @Test
    void failureAndResend() throws Exception {
        String email = "failed-user@test.com";
        doThrow(new IllegalStateException("delivery failed")).when(sender).send(eq(email), anyString(), anyString(), anyString());
        create(email).andExpect(status().isCreated()).andExpect(jsonPath("$.emailSent").value(false));
        User user = userRepository.findByEmail(email).orElseThrow();
        String hash = user.getPasswordHash();
        String oldAccess = jwtService.generateToken(user);
        String oldRefresh = authService.startSession(user).refreshToken();
        reset(sender);
        performAsync(authorized(post("/users/" + user.getId() + "/temporary-password")))
                .andExpect(status().isOk()).andExpect(jsonPath("$.emailSent").value(true));
        String password = captureSecret(email, "Senha temporária: ([A-Za-z2-9]{12})");
        User updated = userRepository.findById(user.getId()).orElseThrow();
        assertThat(updated.getPasswordHash()).isNotEqualTo(hash);
        assertThat(updated.getTokenVersion()).isEqualTo(1);
        mockMvc.perform(get("/users/me").header("Authorization", "Bearer " + oldAccess))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(post("/auth/refresh").header("X-Requested-With", "XMLHttpRequest").cookie(new jakarta.servlet.http.Cookie("suaoficina_refresh", oldRefresh)))
                .andExpect(status().isUnauthorized());
        updated.setPasswordExpiresAt(LocalDateTime.now(clock).minusSeconds(1));
        userRepository.save(updated);
        login(email, password).andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.message").value("Senha temporária expirada. Peça ao administrador um novo envio."));
        login(email, "incorrect").andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.message").value("E-mail ou senha incorretos"));
        login("unknown@test.com", "incorrect").andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.message").value("E-mail ou senha incorretos"));
        updated.setActive(false);
        userRepository.save(updated);
        performAsync(authorized(post("/users/" + user.getId() + "/temporary-password")))
                .andExpect(status().isBadRequest());
        performAsync(authorized(post("/users/999999/temporary-password"))).andExpect(status().isNotFound());
        for (Role role : new Role[]{Role.OPERADOR, Role.MECANICO}) {
            User other = createUser(role.name() + "@test.com", role);
            performAsync(post("/users/" + user.getId() + "/temporary-password")
                    .header("Authorization", bearer(other))).andExpect(status().isForbidden());
            performAsync(post("/users").header("Authorization", bearer(other))
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("{\"name\":\"Other\",\"email\":\"other@test.com\"}"))
                    .andExpect(status().isForbidden());
        }
    }

    @Test
    void resetUsesHashedSingleUseToken() throws Exception {
        User user = createUser("recovery@test.com", Role.OPERADOR);
        user.setMustChangePassword(true);
        user.setPasswordExpiresAt(LocalDateTime.now(clock).plusHours(2));
        userRepository.save(user);
        String generic = forgot(user.getEmail()).andReturn().getResponse().getContentAsString();
        assertThat(forgot("missing@test.com").andReturn().getResponse().getContentAsString()).isEqualTo(generic);
        User inactive = createUser("inactive@test.com", Role.OPERADOR);
        inactive.setActive(false);
        userRepository.save(inactive);
        assertThat(forgot(inactive.getEmail()).andReturn().getResponse().getContentAsString()).isEqualTo(generic);
        String token = captureSecret(user.getEmail(), "token=([A-Za-z0-9_-]{43})");
        var stored = passwordResetTokenRepository.findAll().getFirst();
        assertThat(stored.getTokenHash()).isEqualTo(HexFormat.of().formatHex(
                MessageDigest.getInstance("SHA-256").digest(token.getBytes(StandardCharsets.UTF_8))));
        resetPassword(token, "123").andExpect(status().isBadRequest());
        resetPassword("invalid", "newPassword123").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Link inválido ou expirado."));
        String oldAccess = jwtService.generateToken(user);
        String oldRefresh = authService.startSession(user).refreshToken();
        resetPassword(token, "newPassword123").andExpect(status().isNoContent());
        mockMvc.perform(get("/users/me").header("Authorization", "Bearer " + oldAccess))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(post("/auth/refresh").header("X-Requested-With", "XMLHttpRequest").cookie(new jakarta.servlet.http.Cookie("suaoficina_refresh", oldRefresh)))
                .andExpect(status().isUnauthorized());
        resetPassword(token, "anotherPassword").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Link inválido ou expirado."));
        User changed = userRepository.findById(user.getId()).orElseThrow();
        assertThat(changed.getTokenVersion()).isEqualTo(1);
        assertThat(changed.isMustChangePassword()).isFalse();
        assertThat(changed.getPasswordExpiresAt()).isNull();
        assertThat(passwordResetTokenRepository.findById(stored.getId()).orElseThrow().getUsedAt()).isNotNull();
        login(user.getEmail(), "newPassword123").andExpect(status().isOk());
        verify(sender, never()).send(eq(inactive.getEmail()), anyString(), anyString(), anyString());
        verify(sender, never()).send(eq("missing@test.com"), anyString(), anyString(), anyString());
    }

    @Test
    void requestsKeepThreeLinksAndLimitDelivery() throws Exception {
        User user = createUser("limited@test.com", Role.OPERADOR);
        forgot(user.getEmail());
        String first = captureSecret(user.getEmail(), "token=([A-Za-z0-9_-]{43})");
        clearInvocations(sender);
        forgot(user.getEmail());
        String second = captureSecret(user.getEmail(), "token=([A-Za-z0-9_-]{43})");
        assertThat(passwordResetTokenRepository.findAll()).allMatch(token -> token.getUsedAt() == null);
        clearInvocations(sender);
        forgot(user.getEmail());
        String third = captureSecret(user.getEmail(), "token=([A-Za-z0-9_-]{43})");
        assertThat(passwordResetTokenRepository.findAll()).allMatch(token -> token.getUsedAt() == null);
        clearInvocations(sender);
        forgot(user.getEmail());
        verifyNoInteractions(sender);
        recovery.requestReset(user.getEmail());
        String fourth = captureSecret(user.getEmail(), "token=([A-Za-z0-9_-]{43})");
        resetPassword(first, "newPassword123").andExpect(status().isBadRequest());
        resetPassword(second, "newPassword123").andExpect(status().isNoContent());
        resetPassword(third, "anotherPassword123").andExpect(status().isNoContent());
        resetPassword(fourth, "lastPassword123").andExpect(status().isNoContent());
    }

    @Test
    void expiredResetTokenIsRejected() throws Exception {
        User user = createUser("expired@test.com", Role.OPERADOR);
        forgot(user.getEmail());
        String token = captureSecret(user.getEmail(), "token=([A-Za-z0-9_-]{43})");
        var stored = passwordResetTokenRepository.findAll().getFirst();
        stored.setExpiresAt(LocalDateTime.now(clock).minusSeconds(1));
        passwordResetTokenRepository.save(stored);
        resetPassword(token, "newPassword123").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Link inválido ou expirado."));
    }

    @Test
    void rejectsHeaderInjectionWhenResendingTemporaryPassword() throws Exception {
        User user = createUser("injected@test.com\r\nBcc: victim@test.com", Role.OPERADOR);
        performAsync(authorized(post("/users/" + user.getId() + "/temporary-password")))
                .andExpect(status().isOk()).andExpect(jsonPath("$.emailSent").value(false));
        verifyNoInteractions(sender);
    }

    @Test
    void inactiveUserCannotConsumeLink() throws Exception {
        User user = createUser("disabled-after-link@test.com", Role.OPERADOR);
        forgot(user.getEmail());
        String token = captureSecret(user.getEmail(), "token=([A-Za-z0-9_-]{43})");
        user.setActive(false);
        userRepository.save(user);
        resetPassword(token, "newPassword123").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Link inválido ou expirado."));
        User unchanged = userRepository.findById(user.getId()).orElseThrow();
        assertThat(unchanged.isEnabled()).isFalse();
        assertThat(unchanged.getTokenVersion()).isZero();
        assertThat(passwordResetTokenRepository.findAll().getFirst().getUsedAt()).isNull();
    }

    @Test
    void concurrentResetConsumesLinkOnce() throws Exception {
        User user = createUser("concurrent-reset@test.com", Role.OPERADOR);
        forgot(user.getEmail());
        String token = captureSecret(user.getEmail(), "token=([A-Za-z0-9_-]{43})");
        try (var executor = java.util.concurrent.Executors.newFixedThreadPool(2)) {
            var start = new java.util.concurrent.CountDownLatch(1);
            var first = executor.submit(() -> {
                start.await();
                return resetPassword(token, "firstPassword123").andReturn().getResponse().getStatus();
            });
            var second = executor.submit(() -> {
                start.await();
                return resetPassword(token, "secondPassword123").andReturn().getResponse().getStatus();
            });
            start.countDown();
            assertThat(java.util.List.of(first.get(), second.get())).containsExactlyInAnyOrder(204, 400);
        }
        assertThat(userRepository.findById(user.getId()).orElseThrow().getTokenVersion()).isEqualTo(1);
    }

    @Test
    void adminCannotResendOwnPassword() throws Exception {
        performAsync(authorized(post("/users/" + admin.getId() + "/temporary-password")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Use a troca de senha do seu perfil."));
        verifyNoInteractions(sender);
    }

    @Test
    void resetRejectsEmailAndInvalidPasswordsWithoutConsumingToken() throws Exception {
        User user = createUser("password-policy@test.com", Role.OPERADOR);
        user.setPasswordHash(passwordEncoder.encode("currentPassword123"));
        userRepository.save(user);
        forgot(user.getEmail());
        String token = captureSecret(user.getEmail(), "token=([A-Za-z0-9_-]{43})");
        for (String password : new String[]{" ", "123456789", "x".repeat(73), user.getEmail(), "currentPassword123"}) {
            resetPassword(token, password).andExpect(status().isBadRequest());
        }
        resetPassword(token, "newPassword123").andExpect(status().isNoContent());
    }

    private String captureSecret(String email, String regex) {
        var body = org.mockito.ArgumentCaptor.forClass(String.class);
        verify(sender, timeout(5000)).send(eq(email), anyString(), body.capture(), anyString());
        var matcher = Pattern.compile(regex).matcher(body.getValue());
        assertThat(matcher.find()).isTrue();
        String secret = matcher.group(1);
        assertThat(body.getValue().split(Pattern.quote(secret), -1)).hasSize(2);
        return secret;
    }

    private ResultActions create(String email) throws Exception {
        return performAsync(authorized(post("/users")).contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(Map.of("name", "New User", "email", email))));
    }

    private ResultActions login(String email, String password) throws Exception {
        return mockMvc.perform(post("/auth/login").contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(Map.of("email", email, "password", password))));
    }

    private ResultActions forgot(String email) throws Exception {
        return mockMvc.perform(post("/auth/forgot-password").contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(Map.of("email", email))))
                .andExpect(status().isAccepted());
    }

    private ResultActions resetPassword(String token, String password) throws Exception {
        return mockMvc.perform(post("/auth/reset-password").contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(Map.of("token", token, "newPassword", password))));
    }
}
