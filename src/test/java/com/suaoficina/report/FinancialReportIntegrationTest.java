package com.suaoficina.report;

import com.suaoficina.IntegrationTest;
import com.suaoficina.client.Client;
import com.suaoficina.payment.Payment;
import com.suaoficina.payment.PaymentMethod;
import com.suaoficina.product.Product;
import com.suaoficina.serviceorder.ServiceOrder;
import com.suaoficina.serviceorder.ServiceOrderStatus;
import com.suaoficina.user.Role;
import com.suaoficina.vehicle.Vehicle;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.mockingDetails;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class FinancialReportIntegrationTest extends IntegrationTest {
    @MockitoSpyBean
    private NamedParameterJdbcTemplate jdbc;

    @TestConfiguration
    static class FixedClockConfiguration {
        @Bean
        @Primary
        Clock fixedClock() {
            return Clock.fixed(Instant.parse("2026-03-11T02:30:00Z"), ZoneId.of("America/Sao_Paulo"));
        }
    }

    @Test
    @DisplayName("deve incluir sinais, cartão legado, estornos e saídas pela data local")
    void shouldReportReceiptsAndCash() throws Exception {
        var order = order("Cliente", "ABC1234", ServiceOrderStatus.OPEN, "100");
        payment(order, PaymentMethod.PIX, "30", "2026-03-10T23:29:00", null);
        payment(order, PaymentMethod.CARD, "20", "2026-03-10T00:01:00", null);
        payment(order, PaymentMethod.CASH, "10", "2026-03-09T23:59:00", "2026-03-10T10:00:00");
        payment(order, PaymentMethod.DEBIT_CARD, "5", "2026-03-10T12:00:00", "2026-03-10T13:00:00");
        payment(order, PaymentMethod.CREDIT_CARD, "15", "2026-03-09T23:59:00", null);
        mockMvc.perform(authorized(get("/reports/receipts")).param("startDate", "2026-03-10").param("endDate", "2026-03-10"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.paymentCount").value(2))
                .andExpect(jsonPath("$.totalReceived").value(50)).andExpect(jsonPath("$.reversedTotal").value(15))
                .andExpect(jsonPath("$.salesTotal").value(0))
                .andExpect(jsonPath("$.byMethod.length()").value(5))
                .andExpect(jsonPath("$.byMethod[2].method").value("CARD"))
                .andExpect(jsonPath("$.byMethod[2].total").value(20))
                .andExpect(jsonPath("$.byMethod[0].total").value(0));
        String response = mockMvc.perform(authorized(post("/payables")).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"description\":\"Compra\",\"amount\":12.50,\"dueDate\":\"2026-03-10\"}"))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        long id = objectMapper.readTree(response).get("id").asLong();
        mockMvc.perform(authorized(post("/payables/" + id + "/pay")).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"paymentMethod\":\"PIX\"}")).andExpect(status().isOk());
        mockMvc.perform(authorized(get("/reports/daily-cash")))
                .andExpect(status().isOk()).andExpect(jsonPath("$.date").value("2026-03-10"))
                .andExpect(jsonPath("$.netReceived").value(35))
                .andExpect(jsonPath("$.salesTotal").value(0))
                .andExpect(jsonPath("$.payablesPaidTotal").value(12.50))
                .andExpect(jsonPath("$.payablesByMethod[1].total").value(12.50))
                .andExpect(jsonPath("$.balance").value(22.50));
        var operator = createUser("cash-staff@test.com", Role.OPERADOR);
        mockMvc.perform(get("/reports/daily-cash").header("Authorization", bearer(operator)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.totalReceived").value(50))
                .andExpect(jsonPath("$.reversedTotal").value(15)).andExpect(jsonPath("$.netReceived").value(35))
                .andExpect(jsonPath("$.salesTotal").value(0))
                .andExpect(jsonPath("$.payablesPaidTotal").doesNotExist())
                .andExpect(jsonPath("$.payablesByMethod").doesNotExist())
                .andExpect(jsonPath("$.balance").doesNotExist());
        mockMvc.perform(authorized(get("/reports/daily-cash")).param("date", "2026-03-11"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.message").value("Data não pode ser futura"));
    }

    @Test
    @DisplayName("deve combinar pagamentos de OS e vendas por forma e separar estornos")
    void shouldCombineCounterSales() throws Exception {
        var order = order("Cliente", "ABC1234", ServiceOrderStatus.COMPLETED, "100");
        payment(order, PaymentMethod.PIX, "30", "2026-03-10T12:00:00", null);
        var product = productRepository.save(Product.builder().name("Pneu").salePrice(new BigDecimal("100.00"))
                .stockQuantity(5).build());
        String body = """
                {"items":[{"productId":%d,"quantity":1}],
                "payments":[{"method":"PIX","amount":70},{"method":"CASH","amount":30}]}
                """.formatted(product.getId());
        String response = mockMvc.perform(authorized(post("/sales")).contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        long id = objectMapper.readTree(response).get("id").asLong();
        mockMvc.perform(authorized(get("/reports/receipts")).param("startDate", "2026-03-10").param("endDate", "2026-03-10"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.totalReceived").value(130))
                .andExpect(jsonPath("$.paymentCount").value(3)).andExpect(jsonPath("$.salesTotal").value(100))
                .andExpect(jsonPath("$.byMethod[1].method").value("PIX"))
                .andExpect(jsonPath("$.byMethod[1].count").value(2)).andExpect(jsonPath("$.byMethod[1].total").value(100));
        mockMvc.perform(authorized(post("/sales/" + id + "/cancel")).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"reason\":\"Duplicada\"}")).andExpect(status().isOk());
        mockMvc.perform(authorized(get("/reports/daily-cash")))
                .andExpect(status().isOk()).andExpect(jsonPath("$.totalReceived").value(30))
                .andExpect(jsonPath("$.salesTotal").value(0)).andExpect(jsonPath("$.reversedTotal").value(100))
                .andExpect(jsonPath("$.netReceived").value(-70));
    }

    @Test
    @DisplayName("deve agregar inadimplência do filtro inteiro e manter consultas constantes")
    void shouldAggregateDelinquency() throws Exception {
        var first = order("Maria", "ABC1234", ServiceOrderStatus.COMPLETED, "100");
        payment(first, PaymentMethod.PIX, "25", "2026-03-10T10:00:00", null);
        payment(first, PaymentMethod.CASH, "15", "2026-03-09T10:00:00", "2026-03-10T10:00:00");
        long initialQueries = queryCount(1);
        assertThat(initialQueries).isPositive();
        var second = order("Mariana", "ABC1235", ServiceOrderStatus.COMPLETED, "200");
        payment(second, PaymentMethod.CASH, "50", "2026-03-10T10:00:00", null);
        order("Aberta", "ABC1236", ServiceOrderStatus.OPEN, "500");
        var paid = order("Quitada", "ABC1237", ServiceOrderStatus.COMPLETED, "50");
        payment(paid, PaymentMethod.PIX, "50", "2026-03-10T10:00:00", null);
        assertThat(queryCount(2)).isEqualTo(initialQueries);
        mockMvc.perform(authorized(get("/reports/delinquency")).param("size", "1").param("search", "Mari")
                        .param("minDaysOverdue", "2"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.totalElements").value(2))
                .andExpect(jsonPath("$.totalBalance").value(225)).andExpect(jsonPath("$.clientCount").value(2))
                .andExpect(jsonPath("$.content[0].orderId").value(second.getId()))
                .andExpect(jsonPath("$.content[0].balance").value(150))
                .andExpect(jsonPath("$.content[0].clientPhone").value("11999999999"))
                .andExpect(jsonPath("$.content[0].daysSinceCompletion").value(2));
        mockMvc.perform(authorized(get("/reports/delinquency")).param("minDaysOverdue", "3"))
                .andExpect(jsonPath("$.totalElements").value(0));
        mockMvc.perform(authorized(get("/reports/delinquency")).param("sort", "notes"))
                .andExpect(status().isBadRequest());
    }

    @Test
    @DisplayName("deve negar relatórios financeiros a operador e mecânico e validar períodos")
    void shouldProtectReports() throws Exception {
        for (Role role : List.of(Role.OPERADOR, Role.MECANICO)) {
            var user = createUser(role.name() + "@test.com", role);
            for (String path : List.of("/reports/receipts", "/reports/delinquency", "/payables")) {
                mockMvc.perform(get(path).header("Authorization", bearer(user))).andExpect(status().isForbidden());
            }
        }
        var operator = createUser("cash-operator@test.com", Role.OPERADOR);
        var mechanic = createUser("cash-mechanic@test.com", Role.MECANICO);
        mockMvc.perform(get("/reports/daily-cash").header("Authorization", bearer(operator)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalReceived").isNumber())
                .andExpect(jsonPath("$.reversedTotal").isNumber())
                .andExpect(jsonPath("$.netReceived").isNumber())
                .andExpect(jsonPath("$.salesTotal").isNumber())
                .andExpect(jsonPath("$.payablesPaidTotal").doesNotExist())
                .andExpect(jsonPath("$.payablesByMethod").doesNotExist())
                .andExpect(jsonPath("$.balance").doesNotExist());
        mockMvc.perform(get("/reports/daily-cash").header("Authorization", bearer(mechanic)))
                .andExpect(status().isForbidden());
        mockMvc.perform(authorized(get("/reports/receipts"))).andExpect(status().isBadRequest());
        mockMvc.perform(authorized(get("/reports/receipts")).param("startDate", "2026-03-11").param("endDate", "2026-03-10"))
                .andExpect(status().isBadRequest());
        mockMvc.perform(authorized(get("/reports/delinquency")).param("minDaysOverdue", "-1"))
                .andExpect(status().isBadRequest());
    }

    private long queryCount(int expectedRows) throws Exception {
        clearInvocations(jdbc);
        mockMvc.perform(authorized(get("/reports/delinquency")))
                .andExpect(status().isOk()).andExpect(jsonPath("$.totalElements").value(expectedRows));
        return mockingDetails(jdbc).getInvocations().stream()
                .filter(invocation -> invocation.getMethod().getName().startsWith("query")).count();
    }

    private ServiceOrder order(String name, String plate, ServiceOrderStatus status, String total) {
        var client = clientRepository.save(Client.builder().name(name).phone("11999999999").build());
        var vehicle = vehicleRepository.save(Vehicle.builder().client(client).brand("Honda").model("CG")
                .licensePlate(plate).build());
        var order = ServiceOrder.builder().client(client).vehicle(vehicle).user(admin)
                .status(status).totalAmount(new BigDecimal(total))
                .approvedAt(LocalDateTime.parse("2026-03-08T10:00:00"))
                .completedAt(status == ServiceOrderStatus.COMPLETED ? LocalDateTime.parse("2026-03-08T12:00:00") : null)
                .build();
        return serviceOrderRepository.save(order);
    }

    private void payment(ServiceOrder order, PaymentMethod method, String amount, String paidAt, String reversedAt) {
        var payment = Payment.builder().serviceOrder(order).user(admin).method(method)
                .amount(new BigDecimal(amount)).paidAt(LocalDateTime.parse(paidAt)).build();
        if (reversedAt != null) {
            payment.reverse(admin, "Estorno", LocalDateTime.parse(reversedAt));
        }
        paymentRepository.save(payment);
    }
}
