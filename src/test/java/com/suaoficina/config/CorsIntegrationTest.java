package com.suaoficina.config;

import com.suaoficina.IntegrationTest;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(properties = "cors.allowed-origins=http://192.168.0.10")
class CorsIntegrationTest extends IntegrationTest {

    @Test
    @DisplayName("deve aceitar a origem configurada")
    void shouldAllowConfiguredOrigin() throws Exception {
        mockMvc.perform(options("/auth/login").header("Origin", "http://192.168.0.10")
                .header("Access-Control-Request-Method", "POST"))
                .andExpect(status().isOk())
                .andExpect(header().string("Access-Control-Allow-Origin", "http://192.168.0.10"))
                .andExpect(header().string("Access-Control-Allow-Credentials", "true"));
    }

    @Test
    void shouldRejectWildcardOriginWithCredentials() {
        var config = new SecurityConfig(null, null, null, null);
        org.springframework.test.util.ReflectionTestUtils.setField(config, "allowedCors", java.util.List.of("*"));
        org.assertj.core.api.Assertions.assertThatThrownBy(config::corsConfigurationSource)
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void shouldAllowConfiguredHeaders() throws Exception {
        mockMvc.perform(options("/auth/login").header("Origin", "http://192.168.0.10")
                .header("Access-Control-Request-Method", "POST")
                .header("Access-Control-Request-Headers", "Authorization, Content-Type, Accept, X-Requested-With, Idempotency-Key"))
                .andExpect(status().isOk())
                .andExpect(header().string("Access-Control-Allow-Headers", "Authorization, Content-Type, Accept, X-Requested-With, Idempotency-Key"))
                .andExpect(header().string("Access-Control-Allow-Credentials", "true"));
    }

    @Test
    void shouldRejectUnconfiguredHeader() throws Exception {
        mockMvc.perform(options("/auth/login").header("Origin", "http://192.168.0.10")
                .header("Access-Control-Request-Method", "POST")
                .header("Access-Control-Request-Headers", "X-Unconfigured-Header"))
                .andExpect(status().isForbidden());
    }

    @Test
    void shouldIncludeSecurityHeaders() throws Exception {
        mockMvc.perform(get("/clients"))
                .andExpect(status().isUnauthorized())
                .andExpect(header().string("Referrer-Policy", "no-referrer"))
                .andExpect(header().string("X-Content-Type-Options", "nosniff"))
                .andExpect(header().string("X-Frame-Options", "DENY"))
                .andExpect(header().exists("Cache-Control"));
    }

    @Test
    @DisplayName("deve recusar origem não configurada")
    void shouldRejectNotConfiguredOrigin() throws Exception {
        mockMvc.perform(options("/auth/login").header("Origin", "http://192.168.0.11")
                .header("Access-Control-Request-Method", "POST"))
                .andExpect(status().isForbidden());
    }
}
