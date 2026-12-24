package com.suaoficina.config;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.boot.test.web.server.LocalManagementPort;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.http.HttpStatus;
import org.springframework.test.context.ActiveProfiles;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(
        webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = { "management.server.port=0", "management.server.address=127.0.0.1" })
@ActiveProfiles("test")
class ManagementEndpointsTest {

    @LocalManagementPort
    private int managementPort;

    @LocalServerPort
    private int serverPort;

    @Autowired
    private TestRestTemplate rest;

    @Test
    @DisplayName("expõe a saúde e a liveness na porta de gerenciamento sem detalhes")
    void shouldExposeHealthWithoutDetails() {
        var health = rest.getForEntity("http://127.0.0.1:" + managementPort + "/actuator/health", String.class);
        var liveness = rest.getForEntity("http://127.0.0.1:" + managementPort + "/actuator/health/liveness", String.class);

        assertThat(health.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(health.getBody()).contains("\"status\":\"UP\"").doesNotContain("components").doesNotContain("details");
        assertThat(liveness.getStatusCode()).isEqualTo(HttpStatus.OK);
    }

    @Test
    @DisplayName("não expõe outros endpoints de gerenciamento além de saúde e métricas")
    void shouldNotExposeSensitiveEndpoints() {
        for (String endpoint : new String[] { "env", "beans", "heapdump", "threaddump", "loggers", "configprops" }) {
            var response = rest.getForEntity("http://127.0.0.1:" + managementPort + "/actuator/" + endpoint, String.class);
            assertThat(response.getStatusCode().value()).isIn(401, 403, 404);
        }
    }

    @Test
    @DisplayName("exige autenticação de administrador para as métricas")
    void shouldProtectMetrics() {
        var response = rest.getForEntity("http://127.0.0.1:" + managementPort + "/actuator/metrics", String.class);
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
    }

    @Test
    @DisplayName("não serve o actuator na porta da aplicação")
    void shouldNotServeActuatorOnTheApplicationPort() {
        var response = rest.getForEntity("http://127.0.0.1:" + serverPort + "/api/actuator/health", String.class);
        assertThat(response.getStatusCode().value()).isIn(401, 403, 404);
    }
}
