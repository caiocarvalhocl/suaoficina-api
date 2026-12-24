package com.suaoficina.payable;

import com.suaoficina.IntegrationTest;
import com.suaoficina.supplier.Supplier;
import com.suaoficina.user.Role;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.http.MediaType;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.util.List;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;
import static org.assertj.core.api.Assertions.assertThat;

class PayableIntegrationTest extends IntegrationTest {
    @TestConfiguration
    static class FixedClockConfiguration {
        @Bean
        @Primary
        Clock fixedClock() {
            return Clock.fixed(Instant.parse("2026-03-11T02:30:00Z"), ZoneId.of("America/Sao_Paulo"));
        }
    }

    @Test
    @DisplayName("deve derivar atraso, filtrar e agregar contas no fuso da oficina")
    void shouldFilterAndSummarize() throws Exception {
        var supplier = supplierRepository.save(Supplier.builder().name("Peças").build());
        long overdue = create("Óleo", "2026-03-09", supplier.getId());
        long today = create("Filtro", "2026-03-10", supplier.getId());
        create("Pneu", "2026-03-17", null);
        create("Farol", "2026-03-18", null);
        mockMvc.perform(authorized(get("/payables/" + overdue)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.overdue").value(true));
        mockMvc.perform(authorized(get("/payables/" + today)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.overdue").value(false));
        mockMvc.perform(authorized(get("/payables")).param("overdue", "true")
                        .param("supplierId", supplier.getId().toString()).param("search", "NF")
                        .param("dueFrom", "2026-03-09").param("dueTo", "2026-03-10").param("status", "OPEN"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.content[0].id").value(overdue));
        mockMvc.perform(authorized(get("/payables")).param("overdue", "false"))
                .andExpect(jsonPath("$.totalElements").value(3))
                .andExpect(jsonPath("$.content[0].id").value(today));
        mockMvc.perform(authorized(get("/payables/summary")))
                .andExpect(status().isOk()).andExpect(jsonPath("$.openCount").value(4))
                .andExpect(jsonPath("$.openTotal").value(400)).andExpect(jsonPath("$.overdueCount").value(1))
                .andExpect(jsonPath("$.overdueTotal").value(100)).andExpect(jsonPath("$.dueTodayTotal").value(100))
                .andExpect(jsonPath("$.dueNext7DaysTotal").value(200));
        mockMvc.perform(authorized(get("/dashboard/summary")))
                .andExpect(jsonPath("$.payables.overdueCount").value(1));
        mockMvc.perform(authorized(get("/payables")).param("sort", "notes"))
                .andExpect(status().isBadRequest());
    }

    @Test
    @DisplayName("deve pagar ou cancelar somente uma vez e auditar eventos")
    void shouldEnforceTransitions() throws Exception {
        long id = create("Conta", "2026-03-10", null);
        String url = "/payables/" + id;
        mockMvc.perform(authorized(put(url)).contentType(MediaType.APPLICATION_JSON)
                        .content(body("Alterada", "2026-03-10", null)))
                .andExpect(status().isOk());
        mockMvc.perform(authorized(post(url + "/pay")).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"paymentMethod\":\"CARD\"}"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.message").value("Informe cartão de crédito ou débito"));
        mockMvc.perform(authorized(post(url + "/pay")).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"paymentMethod\":\"PIX\",\"paidAt\":\"2026-03-11T00:00:00\"}"))
                .andExpect(status().isBadRequest());
        mockMvc.perform(authorized(post(url + "/pay")).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"paymentMethod\":\"PIX\",\"paidAmount\":95.50}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("PAID"))
                .andExpect(jsonPath("$.paidAmount").value(95.50)).andExpect(jsonPath("$.paidAt").value("2026-03-10T23:30:00"))
                .andExpect(jsonPath("$.overdue").value(false));
        mockMvc.perform(authorized(post(url + "/pay")).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"paymentMethod\":\"PIX\"}"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.message").value("Conta já paga"));
        mockMvc.perform(authorized(put(url)).contentType(MediaType.APPLICATION_JSON)
                        .content(body("Outra", "2026-03-10", null)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Conta já paga ou cancelada não pode ser alterada"));
        mockMvc.perform(authorized(post(url + "/cancel"))).andExpect(status().isBadRequest());
        long cancelled = create("Cancelar", "2026-03-09", null);
        mockMvc.perform(authorized(post("/payables/" + cancelled + "/cancel")).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"reason\":\"Duplicada\"}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("CANCELLED"))
                .andExpect(jsonPath("$.overdue").value(false));
        mockMvc.perform(authorized(post("/payables/" + cancelled + "/cancel"))).andExpect(status().isBadRequest());
        mockMvc.perform(authorized(post("/payables/" + cancelled + "/pay")).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"paymentMethod\":\"PIX\"}")).andExpect(status().isBadRequest());
        mockMvc.perform(authorized(get("/payables/summary")))
                .andExpect(jsonPath("$.openCount").value(0)).andExpect(jsonPath("$.paidThisMonthTotal").value(95.50));
        assertThat(auditEvents.findAll()).extracting(event -> event.getEvent())
                .contains("PAYABLE_CREATED", "PAYABLE_UPDATED", "PAYABLE_PAID", "PAYABLE_CANCELLED");
    }

    @Test
    @DisplayName("deve rejeitar fornecedor inativo, valor inválido e conta inexistente")
    void shouldValidateRequests() throws Exception {
        var supplier = supplierRepository.save(Supplier.builder().name("Fornecedor").active(false).build());
        mockMvc.perform(authorized(post("/payables")).contentType(MediaType.APPLICATION_JSON)
                        .content(body("Conta", "2026-03-10", supplier.getId())))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.message").value("Fornecedor inativo"));
        long id = create("Conta", "2026-03-10", null);
        mockMvc.perform(authorized(put("/payables/" + id)).contentType(MediaType.APPLICATION_JSON)
                        .content(body("Conta", "2026-03-10", supplier.getId())))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.message").value("Fornecedor inativo"));
        mockMvc.perform(authorized(post("/payables")).contentType(MediaType.APPLICATION_JSON)
                        .content(body("Conta", "2026-03-10", null).replace("100.00", "0.00")))
                .andExpect(status().isBadRequest());
        mockMvc.perform(authorized(get("/payables/99999999"))).andExpect(status().isNotFound());
        mockMvc.perform(authorized(post("/payables")).contentType(MediaType.APPLICATION_JSON)
                        .content(body("Conta", "2026-03-10", 99999999L))).andExpect(status().isNotFound());
    }

    @Test
    @DisplayName("deve limitar todas as operações ao administrador")
    void shouldDenyOtherRoles() throws Exception {
        for (Role role : List.of(Role.OPERADOR, Role.MECANICO)) {
            var user = createUser(role.name() + "@test.com", role);
            for (var request : List.of(get("/payables"), get("/payables/1"), get("/payables/summary"),
                    post("/payables"), put("/payables/1"), post("/payables/1/pay"), post("/payables/1/cancel"))) {
                mockMvc.perform(request.header("Authorization", bearer(user))).andExpect(status().isForbidden());
            }
        }
    }

    private long create(String description, String dueDate, Long supplierId) throws Exception {
        String response = mockMvc.perform(authorized(post("/payables")).contentType(MediaType.APPLICATION_JSON)
                        .content(body(description, dueDate, supplierId)))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.status").value("OPEN"))
                .andReturn().getResponse().getContentAsString();
        return objectMapper.readTree(response).get("id").asLong();
    }

    private String body(String description, String dueDate, Long supplierId) {
        return """
                {"description":"%s","amount":100.00,"dueDate":"%s","supplierId":%s,"invoiceNumber":"NF"}
                """.formatted(description, dueDate, supplierId);
    }
}
