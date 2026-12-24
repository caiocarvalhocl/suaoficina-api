package com.suaoficina.user;

import com.suaoficina.IntegrationTest;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.io.Decoders;
import io.jsonwebtoken.security.Keys;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;

import java.util.Date;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class PasswordSessionIntegrationTest extends IntegrationTest {

    private static final String NEW_PASSWORD = "novaSenha123";

    @Value("${jwt.secret}")
    private String secret;

    private User operator;
    private User other;

    @BeforeEach
    void setUp() {
        operator = createUser("operator@test.com", Role.OPERADOR);
        other = createUser("other@test.com", Role.OPERADOR);
    }

    @Nested
    @DisplayName("PATCH /users/me/password")
    class ChangeMyPassword {

        @Test
        @DisplayName("deve recusar o token de acesso emitido antes da troca")
        void shouldRejectOldAccessToken() throws Exception {
            String oldToken = jwtService.generateToken(operator);
            profile(oldToken).andExpect(status().isOk());

            changeMyPassword(oldToken).andExpect(status().isOk());

            profile(oldToken).andExpect(status().isUnauthorized());
        }

        @Test
        @DisplayName("deve recusar o token de renovação emitido antes da troca")
        void shouldRejectOldRefreshToken() throws Exception {
            String oldRefreshToken = authService.startSession(operator).refreshToken();
            refresh(oldRefreshToken).andExpect(status().isOk());

            changeMyPassword(jwtService.generateToken(operator)).andExpect(status().isOk());

            refresh(oldRefreshToken).andExpect(status().isUnauthorized());
        }

        @Test
        @DisplayName("deve devolver tokens novos que mantêm a sessão de quem trocou a senha")
        void shouldReturnWorkingTokens() throws Exception {
            var response = changeMyPassword(jwtService.generateToken(operator))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.type").value("Bearer"))
                    .andExpect(jsonPath("$.expiresIn").isNumber())
                    .andExpect(jsonPath("$.user.email").value("operator@test.com"))
                    .andExpect(jsonPath("$.refreshToken").doesNotExist())
                    .andExpect(cookie().httpOnly("suaoficina_refresh", true))
                    .andReturn().getResponse();
            String newToken = objectMapper.readTree(response.getContentAsString()).get("token").asText();
            String newRefreshToken = response.getCookie("suaoficina_refresh").getValue();

            profile(newToken).andExpect(status().isOk());
            refresh(newRefreshToken).andExpect(status().isOk());
        }

        @Test
        @DisplayName("deve encerrar as outras sessões do mesmo usuário")
        void shouldEndOtherSessionsOfTheUser() throws Exception {
            String currentSession = jwtService.generateToken(operator);
            String otherSession = jwtService.generateToken(operator);
            String otherSessionRefresh = authService.startSession(operator).refreshToken();

            changeMyPassword(currentSession).andExpect(status().isOk());

            profile(otherSession).andExpect(status().isUnauthorized());
            refresh(otherSessionRefresh).andExpect(status().isUnauthorized());
        }

        @Test
        @DisplayName("deve permitir login com a nova senha e emitir tokens válidos")
        void shouldLoginWithNewPassword() throws Exception {
            changeMyPassword(jwtService.generateToken(operator)).andExpect(status().isOk());

            String body = login(NEW_PASSWORD).andExpect(status().isOk())
                    .andReturn().getResponse().getContentAsString();

            profile(objectMapper.readTree(body).get("token").asText()).andExpect(status().isOk());
            login(PASSWORD).andExpect(status().isUnauthorized());
        }

        @Test
        @DisplayName("não deve afetar as sessões de outros usuários")
        void shouldNotAffectOtherUsers() throws Exception {
            String otherToken = jwtService.generateToken(other);
            String otherRefreshToken = authService.startSession(other).refreshToken();
            String adminToken = jwtService.generateToken(admin);

            changeMyPassword(jwtService.generateToken(operator)).andExpect(status().isOk());

            profile(otherToken).andExpect(status().isOk());
            refresh(otherRefreshToken).andExpect(status().isOk());
            profile(adminToken).andExpect(status().isOk());
        }

        @Test
        @DisplayName("não deve encerrar as sessões quando a senha atual está incorreta")
        void shouldKeepSessionsWhenCurrentPasswordIsWrong() throws Exception {
            String token = jwtService.generateToken(operator);
            String refreshToken = authService.startSession(operator).refreshToken();

            mockMvc.perform(patch("/users/me/password")
                    .header("Authorization", "Bearer " + token)
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("{\"currentPassword\":\"errada\",\"newPassword\":\"" + NEW_PASSWORD + "\"}"))
                    .andExpect(status().isBadRequest());

            profile(token).andExpect(status().isOk());
            refresh(refreshToken).andExpect(status().isOk());
        }

        @Test
        @DisplayName("deve recusar o token sem versão")
        void shouldRejectTokenWithoutVersion() throws Exception {
            String legacyToken = tokenWithoutVersion(operator.getEmail());
            profile(legacyToken).andExpect(status().isUnauthorized());

            changeMyPassword(jwtService.generateToken(operator)).andExpect(status().isOk());

            profile(legacyToken).andExpect(status().isUnauthorized());
        }
    }

    @Nested
    @DisplayName("PATCH /users/{id}/password")
    class ChangePasswordAsAdmin {

        @Test
        @DisplayName("deve encerrar todas as sessões do usuário alterado")
        void shouldEndAllSessionsOfTheTarget() throws Exception {
            String accessToken = jwtService.generateToken(operator);
            String refreshToken = authService.startSession(operator).refreshToken();

            changePasswordAsAdmin(operator).andExpect(status().isOk());

            profile(accessToken).andExpect(status().isUnauthorized());
            refresh(refreshToken).andExpect(status().isUnauthorized());
        }

        @Test
        @DisplayName("não deve encerrar a sessão do admin nem a de outros usuários")
        void shouldNotAffectAdminOrOtherUsers() throws Exception {
            String adminToken = jwtService.generateToken(admin);
            String otherToken = jwtService.generateToken(other);
            String otherRefreshToken = authService.startSession(other).refreshToken();

            mockMvc.perform(patch("/users/" + operator.getId() + "/password")
                    .header("Authorization", "Bearer " + adminToken)
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("{\"password\":\"" + NEW_PASSWORD + "\"}"))
                    .andExpect(status().isOk());

            profile(adminToken).andExpect(status().isOk());
            profile(otherToken).andExpect(status().isOk());
            refresh(otherRefreshToken).andExpect(status().isOk());
        }

        @Test
        @DisplayName("deve permitir que o usuário alterado entre com a nova senha")
        void shouldLoginWithPasswordSetByAdmin() throws Exception {
            changePasswordAsAdmin(operator).andExpect(status().isOk());

            String body = login(NEW_PASSWORD).andExpect(status().isOk())
                    .andReturn().getResponse().getContentAsString();

            profile(objectMapper.readTree(body).get("token").asText()).andExpect(status().isOk());
        }
    }

    @Test
    void rejectsInvalidNewProfilePasswords() throws Exception {
        String token = jwtService.generateToken(operator);
        for (String password : new String[]{" ", "123456789", "x".repeat(73), operator.getEmail()}) {
            mockMvc.perform(patch("/users/me/password")
                    .header("Authorization", "Bearer " + token)
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(objectMapper.writeValueAsString(java.util.Map.of(
                            "currentPassword", PASSWORD, "newPassword", password))))
                    .andExpect(status().isBadRequest());
        }
        profile(token).andExpect(status().isOk());
    }

    @Test
    void changingEmailRequiresCurrentPasswordAndRevokesSessions() throws Exception {
        var session = authService.startSession(operator);
        String access = session.response().token();
        String email = "updated@test.com";
        mockMvc.perform(put("/users/me").header("Authorization", "Bearer " + access)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(java.util.Map.of("name", "Updated", "email", email))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Informe a senha atual para alterar o e-mail"));
        for (String password : new String[]{"wrong", PASSWORD}) {
            mockMvc.perform(put("/users/me").header("Authorization", "Bearer " + access)
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(objectMapper.writeValueAsString(java.util.Map.of(
                            "name", "Updated", "email", email, "currentPassword", password))))
                    .andExpect(password.equals(PASSWORD) ? status().isOk() : status().isBadRequest());
        }
        profile(access).andExpect(status().isUnauthorized());
        refresh(session.refreshToken()).andExpect(status().isUnauthorized());
        org.assertj.core.api.Assertions.assertThat(refreshTokenRepository.findAll())
                .allMatch(token -> token.getRevokedAt() != null);
    }

    @Test
    void rejectsInvalidAdministrativePasswords() throws Exception {
        String currentPassword = "currentPassword123";
        operator.setPasswordHash(passwordEncoder.encode(currentPassword));
        userRepository.save(operator);
        for (String password : new String[]{" ", "123456789", "x".repeat(73), "\u00e9".repeat(37), operator.getEmail(), currentPassword}) {
            mockMvc.perform(authorized(patch("/users/" + operator.getId() + "/password"))
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(objectMapper.writeValueAsString(java.util.Map.of("password", password))))
                    .andExpect(status().isBadRequest());
        }
    }

    private ResultActions changeMyPassword(String token) throws Exception {
        return mockMvc.perform(patch("/users/me/password")
                .header("Authorization", "Bearer " + token)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"currentPassword\":\"" + PASSWORD + "\",\"newPassword\":\"" + NEW_PASSWORD + "\"}"));
    }

    private ResultActions changePasswordAsAdmin(User target) throws Exception {
        return mockMvc.perform(authorized(patch("/users/" + target.getId() + "/password"))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"password\":\"" + NEW_PASSWORD + "\"}"));
    }

    private ResultActions profile(String token) throws Exception {
        return mockMvc.perform(get("/users/me").header("Authorization", "Bearer " + token));
    }

    private ResultActions refresh(String refreshToken) throws Exception {
        return mockMvc.perform(post("/auth/refresh").header("X-Requested-With", "XMLHttpRequest").cookie(new jakarta.servlet.http.Cookie("suaoficina_refresh", refreshToken)));
    }

    private ResultActions login(String password) throws Exception {
        return mockMvc.perform(post("/auth/login")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"email\":\"operator@test.com\",\"password\":\"" + password + "\"}"));
    }

    private String tokenWithoutVersion(String email) {
        return Jwts.builder()
                .claim("type", "access")
                .subject(email)
                .expiration(new Date(System.currentTimeMillis() + 60_000))
                .signWith(Keys.hmacShaKeyFor(Decoders.BASE64.decode(secret)), Jwts.SIG.HS256)
                .compact();
    }
}
