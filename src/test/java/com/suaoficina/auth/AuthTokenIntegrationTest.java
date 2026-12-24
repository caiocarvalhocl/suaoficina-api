package com.suaoficina.auth;

import com.suaoficina.IntegrationTest;
import com.suaoficina.user.Role;
import com.suaoficina.user.User;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import jakarta.servlet.http.Cookie;
import org.springframework.test.web.servlet.ResultActions;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class AuthTokenIntegrationTest extends IntegrationTest {

    private User operator;

    @BeforeEach
    void setUp() {
        operator = createUser("auth-operator@test.com", Role.OPERADOR);
    }

    @Nested
    @DisplayName("POST /auth/login")
    class Login {

        @Test
        @DisplayName("não deve permitir login de usuário desativado")
        void shouldRejectLoginForDeactivatedUser() throws Exception {
            operator.setActive(false);
            operator = userRepository.save(operator);

            mockMvc.perform(post("/auth/login")
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("""
                            {"email": "auth-operator@test.com", "password": "secret123"}
                            """))
                    .andExpect(status().isUnauthorized())
                    .andExpect(jsonPath("$.message").value("E-mail ou senha incorretos"));
        }

        @Test
        @DisplayName("deve permitir login com credenciais em maiúsculo")
        void shouldLoginWithUpperCaseCredentials() throws Exception {
            mockMvc.perform(post("/auth/login")
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("""
                            {"email": "AUTH-OPERATOR@TEST.COM", "password": "secret123"}
                            """))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.user.email").value("auth-operator@test.com"));
        }
    }

    @Test
    void loginIssuesHttpOnlyRefreshCookie() throws Exception {
        login(operator.getEmail(), PASSWORD, "192.0.2.14")
                .andExpect(status().isOk())
                .andExpect(cookie().exists("suaoficina_refresh"))
                .andExpect(cookie().httpOnly("suaoficina_refresh", true))
                .andExpect(cookie().secure("suaoficina_refresh", false))
                .andExpect(cookie().path("suaoficina_refresh", "/api/auth"))
                .andExpect(cookie().maxAge("suaoficina_refresh", 604800))
                .andExpect(header().string("Set-Cookie", org.hamcrest.Matchers.containsString("SameSite=Strict")))
                .andExpect(jsonPath("$.token").isNotEmpty())
                .andExpect(jsonPath("$.refreshToken").doesNotExist());
    }

    @Test
    void missingOrInvalidRefreshCookieClearsCookie() throws Exception {
        mockMvc.perform(post("/auth/refresh").header("X-Requested-With", "XMLHttpRequest"))
                .andExpect(status().isUnauthorized())
                .andExpect(cookie().maxAge("suaoficina_refresh", 0))
                .andExpect(jsonPath("$.message").value("Token de renovação inválido ou expirado"));
        refresh("invalid").andExpect(status().isUnauthorized())
                .andExpect(cookie().maxAge("suaoficina_refresh", 0));
        mockMvc.perform(post("/auth/logout").header("X-Requested-With", "XMLHttpRequest"))
                .andExpect(status().isNoContent())
                .andExpect(cookie().maxAge("suaoficina_refresh", 0));
    }

    @Test
    void refreshAndLogoutRequireAjaxHeader() throws Exception {
        var session = authService.startSession(operator);
        Cookie refresh = new Cookie("suaoficina_refresh", session.refreshToken());
        for (String endpoint : java.util.List.of("/auth/refresh", "/auth/logout")) {
            mockMvc.perform(post(endpoint).cookie(refresh))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.message").value("Cabeçalho obrigatório ausente"));
            mockMvc.perform(post(endpoint).cookie(refresh).header("X-Requested-With", "invalid"))
                    .andExpect(status().isBadRequest());
        }
        refresh(session.refreshToken()).andExpect(status().isOk());
    }

    @Test
    void secureCookieUsesConfiguredNameAndPath() {
        var cookies = new RefreshCookie("custom_refresh", true, "/auth", 604800000L);
        var response = cookies.sessionResponse(authService.startSession(operator));
        assertThat(response.getHeaders().getFirst("Set-Cookie"))
                .contains("custom_refresh=", "Secure", "HttpOnly", "SameSite=Strict", "Path=/auth", "Max-Age=604800");
        assertThat(cookies.clear()).contains("custom_refresh=", "Secure", "HttpOnly", "SameSite=Strict", "Path=/auth", "Max-Age=0");
    }

    @Nested
    @DisplayName("POST /auth/refresh")
    class Refresh {

        @Test
        @DisplayName("deve renovar a sessão com o token de renovação")
        void shouldRefreshWithRefreshToken() throws Exception {
            refresh(authService.startSession(operator).refreshToken())
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.token").isNotEmpty());
        }

        @Test
        @DisplayName("não deve renovar a sessão de usuário desativado")
        void shouldNotRefreshForDeactivatedUser() throws Exception {
            String refreshToken = authService.startSession(operator).refreshToken();
            operator.setActive(false);
            operator = userRepository.save(operator);

            refresh(refreshToken).andExpect(status().isUnauthorized());
        }

        @Test
        @DisplayName("não deve aceitar o token de acesso para renovar a sessão")
        void shouldRejectAccessTokenOnRefresh() throws Exception {
            refresh(jwtService.generateToken(operator)).andExpect(status().isUnauthorized());
        }
    }

    @Nested
    @DisplayName("token de acesso")
    class AccessToken {

        @Test
        @DisplayName("deve recusar a primeira requisição após a desativação")
        void shouldRejectFirstRequestAfterDeactivation() throws Exception {
            String token = jwtService.generateToken(operator);
            getCategories(token).andExpect(status().isOk());

            mockMvc.perform(patch("/users/" + operator.getId() + "/toggle-status")
                    .header("Authorization", bearer(admin)))
                    .andExpect(status().isOk());

            getCategories(token).andExpect(status().isUnauthorized());
        }

        @Test
        @DisplayName("não deve aceitar o token de renovação como token de acesso")
        void shouldRejectRefreshTokenAsAccessToken() throws Exception {
            getCategories(authService.startSession(operator).refreshToken())
                    .andExpect(status().isUnauthorized());
        }

        @Test
        @DisplayName("deve responder acesso negado quando o perfil não permite a ação")
        void shouldReturnForbiddenForActionNotAllowedByRole() throws Exception {
            mockMvc.perform(get("/users").header("Authorization", bearer(operator)))
                    .andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.error").value("Acesso negado"));
        }
    }

    @Nested
    @DisplayName("POST /users")
    class CreateUser {

        @Test
        @DisplayName("deve recusar usuário já existente com e-mail em maiúsculas")
        void shouldReturnBadRequestForExistUserCreateWithUpperCaseCredentials() throws Exception {
            performAsync(post("/users")
                    .header("Authorization", bearer(admin))
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(
                            """
                                    {"name": "auth", "email": "AUTH-OPERATOR@TEST.COM", "role": "OPERADOR"}
                                    """))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.message").value("E-mail já cadastrado"));
        }
    }

    @Test
    void rotationAndReuseRevokesEverySession() throws Exception {
        var session = authService.startSession(operator);
        var other = authService.startSession(operator);
        var response = refresh(session.refreshToken()).andExpect(status().isOk())
                .andExpect(cookie().httpOnly("suaoficina_refresh", true))
                .andExpect(cookie().path("suaoficina_refresh", "/api/auth"))
                .andExpect(cookie().maxAge("suaoficina_refresh", 604800))
                .andExpect(jsonPath("$.refreshToken").doesNotExist())
                .andReturn().getResponse();
        var rotated = objectMapper.readTree(response.getContentAsString());
        String newRefresh = response.getCookie("suaoficina_refresh").getValue();
        assertThat(newRefresh).isNotEqualTo(session.refreshToken());
        refresh(session.refreshToken()).andExpect(status().isUnauthorized())
                .andExpect(cookie().maxAge("suaoficina_refresh", 0))
                .andExpect(jsonPath("$.message").value("Sessão inválida. Faça login novamente."));
        refresh(newRefresh).andExpect(status().isUnauthorized());
        refresh(other.refreshToken()).andExpect(status().isUnauthorized());
        getCategories(rotated.get("token").asText()).andExpect(status().isUnauthorized());
        assertThat(userRepository.findById(operator.getId()).orElseThrow().getTokenVersion()).isEqualTo(1);
        assertThat(refreshTokenRepository.findAll()).allMatch(token -> token.getRevokedAt() != null);
    }

    @Test
    void concurrentRefreshDetectsReuse() throws Exception {
        var session = authService.startSession(operator);
        try (var executor = java.util.concurrent.Executors.newFixedThreadPool(2)) {
            var start = new java.util.concurrent.CountDownLatch(1);
            java.util.concurrent.Callable<Integer> rotate = () -> {
                start.await();
                return refresh(session.refreshToken()).andReturn().getResponse().getStatus();
            };
            var first = executor.submit(rotate);
            var second = executor.submit(rotate);
            start.countDown();
            assertThat(java.util.List.of(first.get(), second.get())).containsExactlyInAnyOrder(200, 401);
        }
        assertThat(userRepository.findById(operator.getId()).orElseThrow().getTokenVersion()).isEqualTo(1);
        assertThat(refreshTokenRepository.findAll()).allMatch(token -> token.getRevokedAt() != null);
    }

    @org.springframework.beans.factory.annotation.Autowired
    private RefreshTokenCleanup cleanup;

    @org.springframework.beans.factory.annotation.Autowired
    private java.time.Clock clock;

    @Test
    void cleanupRetainsRecentlyExpiredTokens() {
        authService.startSession(operator);
        authService.startSession(operator);
        var tokens = refreshTokenRepository.findAll();
        var expired = tokens.get(0);
        var recent = tokens.get(1);
        expired.setExpiresAt(java.time.LocalDateTime.now(clock).minusDays(2));
        recent.setExpiresAt(java.time.LocalDateTime.now(clock).minusHours(12));
        refreshTokenRepository.saveAll(tokens);
        cleanup.cleanExpired();
        assertThat(refreshTokenRepository.findAll()).extracting(RefreshToken::getId).containsExactly(recent.getId());
    }

    @Test
    void queryOnlyIsRejectedAndLogoutRevokesOnlySpecifiedToken() throws Exception {
        var session = authService.startSession(operator);
        var other = authService.startSession(operator);
        mockMvc.perform(post("/auth/refresh").header("X-Requested-With", "XMLHttpRequest").param("refreshToken", session.refreshToken()))
                .andExpect(status().isUnauthorized());
        logout(session.refreshToken()).andExpect(status().isNoContent())
                .andExpect(cookie().maxAge("suaoficina_refresh", 0))
                .andExpect(cookie().path("suaoficina_refresh", "/api/auth"));
        logout(session.refreshToken()).andExpect(status().isNoContent())
                .andExpect(cookie().maxAge("suaoficina_refresh", 0))
                .andExpect(cookie().path("suaoficina_refresh", "/api/auth"));
        logout("invalid").andExpect(status().isNoContent());
        mockMvc.perform(post("/auth/logout").header("X-Requested-With", "XMLHttpRequest")
                .contentType(MediaType.APPLICATION_JSON).content("{\"refreshToken\":\"ignored\"}"))
                .andExpect(status().isNoContent())
                .andExpect(cookie().maxAge("suaoficina_refresh", 0));
        refresh(session.refreshToken()).andExpect(status().isUnauthorized());
        refresh(other.refreshToken()).andExpect(status().isOk());
    }

    @Test
    void reactivationDoesNotRestoreSessions() throws Exception {
        var session = authService.startSession(operator);
        for (int i = 0; i < 2; i++) {
            mockMvc.perform(authorized(patch("/users/" + operator.getId() + "/toggle-status")))
                    .andExpect(status().isOk());
        }
        getCategories(session.response().token()).andExpect(status().isUnauthorized());
        refresh(session.refreshToken()).andExpect(status().isUnauthorized());
        assertThat(userRepository.findById(operator.getId()).orElseThrow().getTokenVersion()).isEqualTo(2);
        assertThat(refreshTokenRepository.findAll()).allMatch(token -> token.getRevokedAt() != null);
    }

    @Test
    void loginFailureLimitIsScopedToEmailAndIp() throws Exception {
        String ip = "192.0.2.10";
        for (int i = 0; i < 5; i++) {
            login(operator.getEmail(), "wrong", ip).andExpect(status().isUnauthorized());
        }
        login(operator.getEmail(), PASSWORD, ip).andExpect(status().isTooManyRequests())
                .andExpect(header().exists("Retry-After"))
                .andExpect(jsonPath("$.message").value("Muitas tentativas. Tente novamente em alguns minutos."));
        login(operator.getEmail(), PASSWORD, "192.0.2.11").andExpect(status().isOk());
        login(admin.getEmail(), PASSWORD, ip).andExpect(status().isOk());
    }

    @Test
    void successfulLoginClearsEmailAndIpFailureCount() throws Exception {
        String ip = "192.0.2.12";
        for (int i = 0; i < 4; i++) {
            login(operator.getEmail(), "wrong", ip).andExpect(status().isUnauthorized());
        }
        login(operator.getEmail(), PASSWORD, ip).andExpect(status().isOk());
        for (int i = 0; i < 5; i++) {
            login(operator.getEmail(), "wrong", ip).andExpect(status().isUnauthorized());
        }
        login(operator.getEmail(), PASSWORD, ip).andExpect(status().isTooManyRequests());
    }

    @Test
    void loginAndRefreshHaveIndependentIpLimits() throws Exception {
        String ip = "192.0.2.13";
        for (int i = 0; i < 30; i++) {
            login("missing" + i + "@test.com", "wrong", ip).andExpect(status().isUnauthorized());
        }
        login(operator.getEmail(), PASSWORD, ip).andExpect(status().isTooManyRequests());
        for (int i = 0; i < 60; i++) {
            refreshFromIp("invalid", ip).andExpect(status().isUnauthorized());
        }
        refreshFromIp("invalid", ip).andExpect(status().isTooManyRequests())
                .andExpect(header().exists("Retry-After"));
    }

    @Test
    void accessExpirationDefaultsToFifteenMinutes() {
        var session = authService.startSession(operator);
        assertThat(session.response().expiresIn()).isEqualTo(900000L);
        var issued = jwtService.extractClaim(session.response().token(), io.jsonwebtoken.Claims::getIssuedAt);
        var expires = jwtService.extractClaim(session.response().token(), io.jsonwebtoken.Claims::getExpiration);
        assertThat(expires.getTime() - issued.getTime()).isEqualTo(900000L);
    }

    private ResultActions login(String email, String password, String ip) throws Exception {
        return mockMvc.perform(post("/auth/login").with(request -> {
            request.setRemoteAddr(ip);
            return request;
        }).contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(java.util.Map.of("email", email, "password", password))));
    }

    private ResultActions refreshFromIp(String token, String ip) throws Exception {
        return mockMvc.perform(post("/auth/refresh").with(request -> {
            request.setRemoteAddr(ip);
            return request;
        }).header("X-Requested-With", "XMLHttpRequest").cookie(new Cookie("suaoficina_refresh", token)));
    }

    private ResultActions logout(String token) throws Exception {
        return mockMvc.perform(post("/auth/logout").header("X-Requested-With", "XMLHttpRequest").cookie(new Cookie("suaoficina_refresh", token)));
    }

    private ResultActions getCategories(String token) throws Exception {
        return mockMvc.perform(get("/categories").header("Authorization", "Bearer " + token));
    }

    private ResultActions refresh(String refreshToken) throws Exception {
        return mockMvc.perform(post("/auth/refresh").header("X-Requested-With", "XMLHttpRequest").cookie(new Cookie("suaoficina_refresh", refreshToken)));
    }
}
