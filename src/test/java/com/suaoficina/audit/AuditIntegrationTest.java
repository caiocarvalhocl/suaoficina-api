package com.suaoficina.audit;

import com.suaoficina.IntegrationTest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.http.MediaType;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@ExtendWith(OutputCaptureExtension.class)
class AuditIntegrationTest extends IntegrationTest {

    @Test
    void shouldAuditBlockedLoginWithoutCredentials(CapturedOutput output) throws Exception {
        String email = "admin@test.com";
        String secret = "invalid-secret";
        String body = objectMapper.writeValueAsString(java.util.Map.of("email", email, "password", secret));
        for (int i = 0; i < 6; i++) {
            mockMvc.perform(post("/auth/login").with(request -> {
                        request.setRemoteAddr("192.0.2.90");
                        return request;
                    }).contentType(MediaType.APPLICATION_JSON).content(body))
                    .andExpect(i < 5 ? status().isUnauthorized() : status().isTooManyRequests());
        }
        var lines = output.getAll().lines().filter(line -> line.contains("event=LOGIN_")).toList();
        assertThat(lines).anyMatch(line -> line.contains("event=LOGIN_BLOCKED actor=anonymous ip=192.0.2.90"));
        assertThat(lines).allSatisfy(line -> assertThat(line).doesNotContain(email, secret));
    }

    @Test
    void shouldAuditLoginWithoutCredentialsOrTokens(CapturedOutput output) throws Exception {
        String email = "admin@test.com";
        String password = "secret123";
        var response = mockMvc.perform(post("/auth/login").with(request -> {
                    request.setRemoteAddr("192.0.2.88");
                    return request;
                }).contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(java.util.Map.of("email", email, "password", password))))
                .andExpect(status().isOk()).andReturn().getResponse();
        var body = objectMapper.readTree(response.getContentAsString());
        mockMvc.perform(post("/auth/login").with(request -> {
                    request.setRemoteAddr("192.0.2.89");
                    return request;
                }).contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(java.util.Map.of("email", email, "password", "wrong-secret"))))
                .andExpect(status().isUnauthorized());

        var lines = output.getAll().lines().filter(line -> line.contains("event=LOGIN_")).toList();
        assertThat(lines).anyMatch(line -> line.contains("event=LOGIN_SUCCESS actor=" + admin.getId() + " userId=" + admin.getId()))
                .anyMatch(line -> line.contains("event=LOGIN_FAILURE actor=anonymous ip=192.0.2.89"));
        assertThat(lines).allSatisfy(line -> assertThat(line).doesNotContain(email, password, "wrong-secret",
                body.get("token").asText(), response.getCookie("suaoficina_refresh").getValue()));
    }
}
