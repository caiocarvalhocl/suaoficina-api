package com.suaoficina.auth;

import com.suaoficina.IntegrationTest;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.ResultActions;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@TestPropertySource(properties = "app.security.trust-forwarded-headers=true")
class ForwardedIpIntegrationTest extends IntegrationTest {

    @Test
    void changingFirstForwardedAddressDoesNotBypassLoginLimit() throws Exception {
        for (int attempt = 1; attempt <= 5; attempt++) {
            login("198.51.100." + attempt + ", 192.0.2.1", "wrong")
                    .andExpect(status().isUnauthorized());
        }
        login("198.51.100.6, 192.0.2.1", PASSWORD).andExpect(status().isTooManyRequests());
        login("198.51.100.6, 192.0.2.2", PASSWORD).andExpect(status().isOk());
    }

    private ResultActions login(String forwarded, String password) throws Exception {
        return mockMvc.perform(post("/auth/login").header("X-Forwarded-For", forwarded)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(new LoginRequest(admin.getEmail(), password))));
    }
}
