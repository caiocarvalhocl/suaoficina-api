package com.suaoficina.report;

import com.suaoficina.IntegrationTest;
import com.suaoficina.client.Client;
import com.suaoficina.product.Product;
import com.suaoficina.serviceorder.ServiceOrder;
import com.suaoficina.serviceorder.ServiceOrderItem;
import com.suaoficina.serviceorder.ServiceOrderItemType;
import com.suaoficina.serviceorder.ServiceOrderService;
import com.suaoficina.serviceorder.ServiceOrderStatus;
import com.suaoficina.user.Role;
import com.suaoficina.user.User;
import com.suaoficina.vehicle.Vehicle;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.test.web.servlet.ResultActions;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.assertj.core.api.Assertions.assertThat;

class RevenueReportIntegrationTest extends IntegrationTest {

    private static final LocalDate DAY = LocalDate.of(2026, 3, 10);

    @TestConfiguration
    static class FixedClockConfiguration {

        @Bean
        @Primary
        Clock fixedClock(@Qualifier("clock") Clock clock) {
            return Clock.fixed(Instant.parse("2026-03-11T02:30:00Z"), clock.getZone());
        }
    }

    @Autowired
    private ServiceOrderService serviceOrderService;

    private Client client;
    private Vehicle vehicle;
    private Product product;

    @BeforeEach
    void setUp() {
        client = clientRepository.save(Client.builder().name("Cliente").build());
        vehicle = vehicleRepository.save(Vehicle.builder()
                .client(client)
                .licensePlate("ABC1234")
                .brand("Honda")
                .model("CG 160")
                .build());
        product = productRepository.save(Product.builder()
                .name("Óleo 10W40")
                .salePrice(new BigDecimal("45.00"))
                .stockQuantity(50)
                .build());
    }

    @Nested
    @DisplayName("GET /reports/revenue")
    class Revenue {

        @Test
        void shouldReportLateBrasiliaCompletionOnTheSameDay() throws Exception {
            ServiceOrder order = baseOrder(ServiceOrderStatus.IN_PROGRESS, null);
            order.setServicesAmount(new BigDecimal("100.00"));
            order.setTotalAmount(new BigDecimal("100.00"));
            order.getItems().add(service(order, "100.00"));
            Long orderId = serviceOrderRepository.save(order).getId();

            var completed = serviceOrderService.changeStatus(orderId, ServiceOrderStatus.COMPLETED, admin);

            assertThat(completed.completedAt()).isEqualTo(DAY.atTime(23, 30));
            report(DAY, DAY)
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.orderCount").value(1))
                    .andExpect(jsonPath("$.salesCount").value(0))
                    .andExpect(jsonPath("$.salesRevenue").value(0))
                    .andExpect(jsonPath("$.combinedRevenue").value(100))
                    .andExpect(jsonPath("$.totalRevenue").value(100.00));
            report(DAY.plusDays(1), DAY.plusDays(1))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.orderCount").value(0));
        }

        @Test
        void shouldIncludeAddendumRevenueOnlyAfterApprovalAndCompletion() throws Exception {
            ServiceOrder order = baseOrder(ServiceOrderStatus.QUOTE, null);
            order.setServicesAmount(new BigDecimal("100.00"));
            order.setTotalAmount(new BigDecimal("100.00"));
            order.getItems().add(service(order, "100.00"));
            Long id = serviceOrderRepository.save(order).getId();
            serviceOrderService.approve(id, admin);
            serviceOrderService.changeStatus(id, ServiceOrderStatus.IN_PROGRESS, admin);
            serviceOrderService.addItem(id, new com.suaoficina.serviceorder.ServiceOrderItemRequest(
                    ServiceOrderItemType.SERVICE, null, "Extra", 1, new BigDecimal("50.00")), admin);

            report(DAY, DAY).andExpect(jsonPath("$.orderCount").value(0));
            serviceOrderService.approve(id, admin);
            serviceOrderService.changeStatus(id, ServiceOrderStatus.COMPLETED, admin);

            report(DAY, DAY)
                    .andExpect(jsonPath("$.orderCount").value(1))
                    .andExpect(jsonPath("$.totalRevenue").value(150.00))
                    .andExpect(jsonPath("$.servicesAmount").value(150.00));
        }

        @Test
        @DisplayName("deve somar total, serviços, peças e descontos das ordens concluídas no período")
        void shouldSumCompletedOrders() throws Exception {
            completedOrder(DAY.atTime(10, 0), "100.00", "50.00", "10.00", "20.00");
            completedOrder(DAY.plusDays(1).atTime(15, 30), "200.00", "0.00", "0.00", null);

            report(DAY, DAY.plusDays(1))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.startDate").value("2026-03-10"))
                    .andExpect(jsonPath("$.endDate").value("2026-03-11"))
                    .andExpect(jsonPath("$.orderCount").value(2))
                    .andExpect(jsonPath("$.servicesAmount").value(300.00))
                    .andExpect(jsonPath("$.partsAmount").value(50.00))
                    .andExpect(jsonPath("$.discountAmount").value(10.00))
                    .andExpect(jsonPath("$.totalRevenue").value(340.00))
                    .andExpect(jsonPath("$.averageTicket").value(170.00));
        }

        @Test
        @DisplayName("deve incluir as ordens concluídas no primeiro e no último instante do período")
        void shouldIncludeBothBoundaryDays() throws Exception {
            completedOrder(DAY.atStartOfDay(), "10.00", "0.00", "0.00", null);
            completedOrder(DAY.plusDays(2).atTime(23, 59, 59, 999_000_000), "20.00", "0.00", "0.00", null);

            report(DAY, DAY.plusDays(2))
                    .andExpect(jsonPath("$.orderCount").value(2))
                    .andExpect(jsonPath("$.totalRevenue").value(30.00));
        }

        @Test
        @DisplayName("deve excluir as ordens concluídas um instante antes ou depois do período")
        void shouldExcludeOrdersJustOutsideThePeriod() throws Exception {
            completedOrder(DAY.atStartOfDay().minusNanos(1_000), "10.00", "0.00", "0.00", null);
            completedOrder(DAY.plusDays(1).atStartOfDay(), "20.00", "0.00", "0.00", null);
            completedOrder(DAY.atTime(12, 0), "40.00", "0.00", "0.00", null);

            report(DAY, DAY)
                    .andExpect(jsonPath("$.orderCount").value(1))
                    .andExpect(jsonPath("$.totalRevenue").value(40.00));
        }

        @Test
        @DisplayName("deve usar a data de conclusão e não a de abertura")
        void shouldUseCompletionDateInsteadOfCreationDate() throws Exception {
            completedOrder(LocalDate.now().minusYears(1).atTime(9, 0), "70.00", "0.00", "0.00", null);

            report(LocalDate.now().minusDays(1), LocalDate.now().plusDays(1))
                    .andExpect(jsonPath("$.orderCount").value(0));
            report(LocalDate.now().minusYears(1), LocalDate.now().minusYears(1))
                    .andExpect(jsonPath("$.orderCount").value(1))
                    .andExpect(jsonPath("$.totalRevenue").value(70.00));
        }

        @Test
        @DisplayName("deve ignorar ordens canceladas e não concluídas")
        void shouldIgnoreCancelledAndUnfinishedOrders() throws Exception {
            order(ServiceOrderStatus.CANCELLED, DAY.atTime(10, 0), "500.00");
            order(ServiceOrderStatus.IN_PROGRESS, null, "600.00");
            order(ServiceOrderStatus.OPEN, DAY.atTime(10, 0), "700.00");
            order(ServiceOrderStatus.WAITING_PARTS, null, "800.00");
            order(ServiceOrderStatus.QUOTE, DAY.atTime(10, 0), "900.00");
            order(ServiceOrderStatus.REJECTED, DAY.atTime(10, 0), "1000.00");
            completedOrder(DAY.atTime(11, 0), "90.00", "0.00", "0.00", null);

            report(DAY, DAY)
                    .andExpect(jsonPath("$.orderCount").value(1))
                    .andExpect(jsonPath("$.totalRevenue").value(90.00));
        }

        @Test
        @DisplayName("deve devolver zeros, sem erro, quando não há ordens no período")
        void shouldReturnZeroesForEmptyPeriod() throws Exception {
            report(DAY, DAY)
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.orderCount").value(0))
                    .andExpect(jsonPath("$.totalRevenue").value(0.00))
                    .andExpect(jsonPath("$.averageTicket").value(0.00))
                    .andExpect(jsonPath("$.servicesAmount").value(0.00))
                    .andExpect(jsonPath("$.partsAmount").value(0.00))
                    .andExpect(jsonPath("$.discountAmount").value(0.00))
                    .andExpect(jsonPath("$.costAmount").value(0.00))
                    .andExpect(jsonPath("$.marginAmount").value(0.00))
                    .andExpect(jsonPath("$.itemsWithUnknownCost").value(0))
                    .andExpect(jsonPath("$.ordersWithUnknownCost").value(0));
        }

        @Test
        @DisplayName("deve calcular o custo e a margem conhecidos e contar os itens de custo desconhecido")
        void shouldReportKnownMarginAndUnknownCostCounts() throws Exception {
            completedOrder(DAY.atTime(9, 0), "100.00", "60.00", "10.00", "20.00");
            completedOrder(DAY.atTime(10, 0), "100.00", "60.00", "0.00", null);
            completedOrder(DAY.atTime(11, 0), "50.00", "0.00", "0.00", null);

            report(DAY, DAY)
                    .andExpect(jsonPath("$.totalRevenue").value(360.00))
                    .andExpect(jsonPath("$.costAmount").value(20.00))
                    .andExpect(jsonPath("$.marginAmount").value(340.00))
                    .andExpect(jsonPath("$.itemsWithUnknownCost").value(1))
                    .andExpect(jsonPath("$.ordersWithUnknownCost").value(1));
        }

        @Test
        @DisplayName("deve multiplicar o custo conhecido pela quantidade do item")
        void shouldMultiplyKnownCostByQuantity() throws Exception {
            ServiceOrder order = baseOrder(ServiceOrderStatus.COMPLETED, DAY.atTime(10, 0));
            order.setPartsAmount(new BigDecimal("90.00"));
            order.setTotalAmount(new BigDecimal("90.00"));
            order.getItems().add(part(order, 2, "45.00", "20.00"));
            serviceOrderRepository.save(order);

            report(DAY, DAY)
                    .andExpect(jsonPath("$.costAmount").value(40.00))
                    .andExpect(jsonPath("$.marginAmount").value(50.00));
        }

        @Test
        @DisplayName("deve recusar o operador")
        void shouldRejectOperator() throws Exception {
            User operator = createUser("operator@test.com", Role.OPERADOR);

            mockMvc.perform(get("/reports/revenue")
                    .param("startDate", DAY.toString())
                    .param("endDate", DAY.toString())
                    .header("Authorization", bearer(operator)))
                    .andExpect(status().isForbidden());
        }

        @Test
        @DisplayName("deve recusar quem não está autenticado")
        void shouldRejectAnonymous() throws Exception {
            mockMvc.perform(get("/reports/revenue")
                    .param("startDate", DAY.toString())
                    .param("endDate", DAY.toString()))
                    .andExpect(status().isUnauthorized());
        }

        @Test
        @DisplayName("deve exigir a data inicial")
        void shouldRequireStartDate() throws Exception {
            mockMvc.perform(authorized(get("/reports/revenue")).param("endDate", DAY.toString()))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.message").value("Data inicial é obrigatória"));
        }

        @Test
        @DisplayName("deve exigir a data final")
        void shouldRequireEndDate() throws Exception {
            mockMvc.perform(authorized(get("/reports/revenue")).param("startDate", DAY.toString()))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.message").value("Data final é obrigatória"));
        }

        @Test
        @DisplayName("não deve aceitar data inicial posterior à final")
        void shouldRejectStartAfterEnd() throws Exception {
            report(DAY.plusDays(1), DAY)
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.message").value("A data inicial não pode ser posterior à data final"));
        }

        @Test
        @DisplayName("não deve aceitar data fora do formato yyyy-MM-dd")
        void shouldRejectMalformedDate() throws Exception {
            mockMvc.perform(authorized(get("/reports/revenue"))
                    .param("startDate", "10/03/2026")
                    .param("endDate", DAY.toString()))
                    .andExpect(status().isBadRequest());
        }
    }

    private ResultActions report(LocalDate start, LocalDate end) throws Exception {
        return mockMvc.perform(authorized(get("/reports/revenue"))
                .param("startDate", start.toString())
                .param("endDate", end.toString()));
    }

    private void completedOrder(LocalDateTime completedAt, String services, String parts, String discount,
            String partUnitCost) {
        ServiceOrder order = baseOrder(ServiceOrderStatus.COMPLETED, completedAt);
        BigDecimal servicesAmount = new BigDecimal(services);
        BigDecimal partsAmount = new BigDecimal(parts);
        BigDecimal discountAmount = new BigDecimal(discount);
        order.setServicesAmount(servicesAmount);
        order.setPartsAmount(partsAmount);
        order.setDiscountAmount(discountAmount);
        order.setTotalAmount(servicesAmount.add(partsAmount).subtract(discountAmount));
        if (servicesAmount.signum() > 0) {
            order.getItems().add(service(order, services));
        }
        if (partsAmount.signum() > 0) {
            order.getItems().add(part(order, 1, parts, partUnitCost));
        }
        serviceOrderRepository.save(order);
    }

    private void order(ServiceOrderStatus status, LocalDateTime completedAt, String total) {
        ServiceOrder order = baseOrder(status, completedAt);
        order.setServicesAmount(new BigDecimal(total));
        order.setTotalAmount(new BigDecimal(total));
        order.getItems().add(service(order, total));
        serviceOrderRepository.save(order);
    }

    private ServiceOrder baseOrder(ServiceOrderStatus status, LocalDateTime completedAt) {
        return ServiceOrder.builder()
                .client(client)
                .vehicle(vehicle)
                .user(admin)
                .status(status)
                .completedAt(completedAt)
                .build();
    }

    private ServiceOrderItem service(ServiceOrder order, String price) {
        return ServiceOrderItem.builder()
                .serviceOrder(order)
                .type(ServiceOrderItemType.SERVICE)
                .description("Revisão")
                .quantity(1)
                .unitPrice(new BigDecimal(price))
                .build();
    }

    private ServiceOrderItem part(ServiceOrder order, int quantity, String unitPrice, String unitCost) {
        return ServiceOrderItem.builder()
                .serviceOrder(order)
                .type(ServiceOrderItemType.PART)
                .product(product)
                .description("Óleo 10W40")
                .quantity(quantity)
                .unitPrice(new BigDecimal(unitPrice))
                .unitCost(unitCost == null ? null : new BigDecimal(unitCost))
                .build();
    }
}
