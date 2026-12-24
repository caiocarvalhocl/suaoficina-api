package com.suaoficina.sale;

import com.suaoficina.IntegrationTest;
import com.suaoficina.product.Product;
import com.suaoficina.user.Role;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.http.MediaType;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class SaleIntegrationTest extends IntegrationTest {
    @TestConfiguration
    static class FixedClockConfiguration {
        @Bean
        @Primary
        Clock fixedClock() {
            return Clock.fixed(Instant.parse("2026-03-11T02:30:00Z"), ZoneId.of("America/Sao_Paulo"));
        }
    }

    private Product product;

    @BeforeEach
    void setUp() {
        product = productRepository.save(Product.builder().name("Filtro").salePrice(new BigDecimal("25.00"))
                .stockQuantity(10).build());
    }

    @Test
    @DisplayName("deve concluir venda paga, repetir a chave sem baixar estoque e cancelar uma única vez")
    void shouldCreateReplayAndCancel() throws Exception {
        String body = body(2, "45", "PIX");
        String response = mockMvc.perform(authorized(post("/sales")).header("Idempotency-Key", "sale-1")
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.status").value("COMPLETED"))
                .andExpect(jsonPath("$.subtotalAmount").value(50)).andExpect(jsonPath("$.totalAmount").value(45))
                .andExpect(jsonPath("$.items[0].description").value("Filtro"))
                .andExpect(jsonPath("$.items[0].unitPrice").value(25))
                .andExpect(jsonPath("$.payments[0].paidAt").value("2026-03-10T23:30:00"))
                .andReturn().getResponse().getContentAsString();
        long id = objectMapper.readTree(response).get("id").asLong();
        mockMvc.perform(authorized(post("/sales")).header("Idempotency-Key", "sale-1")
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isOk()).andExpect(jsonPath("$.id").value(id));
        mockMvc.perform(authorized(post("/sales")).header("Idempotency-Key", "sale-1")
                        .contentType(MediaType.APPLICATION_JSON).content(body(1, "20", "PIX")))
                .andExpect(status().isConflict());
        assertThat(productRepository.findById(product.getId()).orElseThrow().getStockQuantity()).isEqualTo(8);
        mockMvc.perform(authorized(get("/sales")).param("search", "filtro").param("createdFrom", "2026-03-10")
                        .param("createdTo", "2026-03-10").param("status", "COMPLETED"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.totalElements").value(1));
        mockMvc.perform(authorized(get("/reports/revenue")).param("startDate", "2026-03-10").param("endDate", "2026-03-10"))
                .andExpect(jsonPath("$.salesCount").value(1)).andExpect(jsonPath("$.salesRevenue").value(45))
                .andExpect(jsonPath("$.totalRevenue").value(0)).andExpect(jsonPath("$.combinedRevenue").value(45));
        mockMvc.perform(authorized(get("/reports/daily-cash")))
                .andExpect(jsonPath("$.salesTotal").value(45)).andExpect(jsonPath("$.totalReceived").value(45));
        mockMvc.perform(authorized(post("/sales/" + id + "/cancel")).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"reason\":\"Duplicada\"}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.cancelled").value(true))
                .andExpect(jsonPath("$.payments[0].reversed").value(true))
                .andExpect(jsonPath("$.payments[0].reversalReason").value("Duplicada"));
        mockMvc.perform(authorized(post("/sales/" + id + "/cancel")).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"reason\":\"Duplicada\"}"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.message").value("Venda já cancelada"));
        assertThat(productRepository.findById(product.getId()).orElseThrow().getStockQuantity()).isEqualTo(10);
        assertThat(stockMovementRepository.count()).isEqualTo(2);
        mockMvc.perform(authorized(get("/reports/receipts")).param("startDate", "2026-03-10").param("endDate", "2026-03-10"))
                .andExpect(jsonPath("$.salesTotal").value(0)).andExpect(jsonPath("$.reversedTotal").value(45));
        mockMvc.perform(authorized(get("/reports/revenue")).param("startDate", "2026-03-10").param("endDate", "2026-03-10"))
                .andExpect(jsonPath("$.salesCount").value(0)).andExpect(jsonPath("$.salesRevenue").value(0));
        assertThat(auditEvents.findAll()).extracting(event -> event.getEvent()).contains("SALE_CREATED", "SALE_CANCELLED");
    }

    @Test
    @DisplayName("deve rejeitar falta de estoque, pagamento divergente e cartão legado sem persistir venda")
    void shouldRejectInvalidSales() throws Exception {
        mockMvc.perform(authorized(post("/sales")).contentType(MediaType.APPLICATION_JSON).content(body(11, "270", "PIX")))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.message").value("Estoque insuficiente. Disponível: 10"));
        mockMvc.perform(authorized(post("/sales")).contentType(MediaType.APPLICATION_JSON).content(body(2, "40", "PIX")))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.message").value("A soma dos pagamentos deve ser igual ao total da venda"));
        mockMvc.perform(authorized(post("/sales")).contentType(MediaType.APPLICATION_JSON).content(body(2, "45", "CARD")))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.message").value("Informe cartão de crédito ou débito"));
        assertThat(saleRepository.count()).isZero();
        assertThat(stockMovementRepository.count()).isZero();
        assertThat(productRepository.findById(product.getId()).orElseThrow().getStockQuantity()).isEqualTo(10);
    }

    @Test
    @DisplayName("deve permitir operador vender e consultar, reservar cancelamento ao administrador e bloquear mecânico")
    void shouldEnforceRoles() throws Exception {
        var operator = createUser("operator@test.com", Role.OPERADOR);
        var mechanic = createUser("mechanic@test.com", Role.MECANICO);
        String response = mockMvc.perform(post("/sales").header("Authorization", bearer(operator))
                        .contentType(MediaType.APPLICATION_JSON).content(body(2, "45", "PIX")))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        long id = objectMapper.readTree(response).get("id").asLong();
        mockMvc.perform(get("/sales/" + id).header("Authorization", bearer(operator))).andExpect(status().isOk());
        mockMvc.perform(post("/sales/" + id + "/cancel").header("Authorization", bearer(operator)))
                .andExpect(status().isForbidden());
        for (var request : java.util.List.of(get("/sales"), get("/sales/" + id), post("/sales"), post("/sales/" + id + "/cancel"))) {
            mockMvc.perform(request.header("Authorization", bearer(mechanic))).andExpect(status().isForbidden());
        }
        mockMvc.perform(authorized(get("/sales/999999"))).andExpect(status().isNotFound());
        mockMvc.perform(authorized(get("/sales")).param("sort", "notes")).andExpect(status().isBadRequest());
    }

    private String body(int quantity, String amount, String method) {
        return """
                {"customerName":"Avulso","discountAmount":5,"items":[{"productId":%d,"quantity":%d}],
                "payments":[{"method":"%s","amount":%s}]}
                """.formatted(product.getId(), quantity, method, amount);
    }
}
