package com.suaoficina.report;

import com.suaoficina.IntegrationTest;
import com.suaoficina.client.Client;
import com.suaoficina.serviceorder.ServiceOrder;
import com.suaoficina.serviceorder.ServiceOrderItem;
import com.suaoficina.serviceorder.ServiceOrderItemType;
import com.suaoficina.serviceorder.ServiceOrderStatus;
import com.suaoficina.user.Role;
import com.suaoficina.user.User;
import com.suaoficina.vehicle.Vehicle;
import jakarta.persistence.EntityManagerFactory;
import org.hibernate.SessionFactory;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class MechanicReportIntegrationTest extends IntegrationTest {

    private static final LocalDate DAY = LocalDate.of(2026, 3, 10);
    private static final String PATH = "/reports/mechanics";

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private EntityManagerFactory entityManagerFactory;

    private Client client;
    private Vehicle vehicle;
    private User amy;
    private User zed;

    @BeforeEach
    void setUp() {
        client = clientRepository.save(Client.builder().name("Cliente").build());
        vehicle = vehicleRepository.save(Vehicle.builder().client(client).licensePlate("ABC1234")
                .brand("Honda").model("CG").build());
        amy = createUser("amy@test.com", Role.MECANICO);
        zed = createUser("zed@test.com", Role.MECANICO);
    }

    @Test
    void shouldAggregateCompletedOrdersAndAllocateDiscounts() throws Exception {
        saveReportOrders();
        createUser("idle@test.com", Role.MECANICO);
        zed.setActive(false);
        userRepository.save(zed);
        saveOrder(amy, ServiceOrderStatus.COMPLETED, DAY.atStartOfDay().minusNanos(1000), 60, "500", "0", "0");
        saveOrder(amy, ServiceOrderStatus.COMPLETED, DAY.plusDays(2).atStartOfDay(), 60, "500", "0", "0");
        saveOrder(amy, ServiceOrderStatus.CANCELLED, DAY.atTime(10, 0), 60, "500", "0", "0");
        saveOrder(amy, ServiceOrderStatus.OPEN, DAY.atTime(10, 0), 60, "500", "0", "0");
        saveOrder(amy, ServiceOrderStatus.IN_PROGRESS, null, 60, "500", "0", "0");
        saveOrder(amy, ServiceOrderStatus.COMPLETED, null, 60, "500", "0", "0");

        report(admin)
                .andExpect(jsonPath("$.from").value("2026-03-10"))
                .andExpect(jsonPath("$.to").value("2026-03-11"))
                .andExpect(jsonPath("$.mechanics.length()").value(3))
                .andExpect(jsonPath("$.mechanics[0].mechanicId").value(amy.getId()))
                .andExpect(jsonPath("$.mechanics[0].mechanicName").value(amy.getName()))
                .andExpect(jsonPath("$.mechanics[0].completedOrders").value(2))
                .andExpect(jsonPath("$.mechanics[0].laborRevenue").value(80.00))
                .andExpect(jsonPath("$.mechanics[0].partsRevenue").value(40.00))
                .andExpect(jsonPath("$.mechanics[0].totalRevenue").value(120.00))
                .andExpect(jsonPath("$.mechanics[0].averageCompletionHours").value(1.1))
                .andExpect(jsonPath("$.mechanics[1].mechanicId").value(nullValue()))
                .andExpect(jsonPath("$.mechanics[1].mechanicName").value("Sem mecânico responsável"))
                .andExpect(jsonPath("$.mechanics[2].mechanicId").value(zed.getId()))
                .andExpect(jsonPath("$.totals.completedOrders").value(4))
                .andExpect(jsonPath("$.totals.laborRevenue").value(100.00))
                .andExpect(jsonPath("$.totals.partsRevenue").value(60.00))
                .andExpect(jsonPath("$.totals.totalRevenue").value(160.00))
                .andExpect(jsonPath("$.totals.averageCompletionHours").value(2.0));
    }

    @Test
    void shouldPreserveOriginalApprovalTimeWhenReportingAnAddendum() throws Exception {
        var order = ServiceOrder.builder().client(client).vehicle(vehicle).user(admin).responsible(amy)
                .status(ServiceOrderStatus.IN_PROGRESS).approvedAt(DAY.atTime(8, 0))
                .servicesAmount(new BigDecimal("100")).totalAmount(new BigDecimal("100"))
                .approvedTotal(new BigDecimal("100")).build();
        order.getItems().add(ServiceOrderItem.builder().serviceOrder(order)
                .type(ServiceOrderItemType.SERVICE).description("Original").unitPrice(new BigDecimal("100")).build());
        order.getItems().add(ServiceOrderItem.builder().serviceOrder(order)
                .type(ServiceOrderItemType.SERVICE).description("Extra").unitPrice(new BigDecimal("50"))
                .pendingApproval(true).build());
        order.setServicesAmount(new BigDecimal("150"));
        order.setTotalAmount(new BigDecimal("150"));
        Long id = serviceOrderRepository.save(order).getId();
        report(admin).andExpect(jsonPath("$.totals.completedOrders").value(0));

        mockMvc.perform(authorized(org.springframework.test.web.servlet.request.MockMvcRequestBuilders
                        .post("/service-orders/{id}/approval", id)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.hasPendingAddendum").value(false));
        jdbc.update("UPDATE service_orders SET status = 'COMPLETED', completed_at = ? WHERE id = ?",
                DAY.atTime(10, 0), id);

        report(admin)
                .andExpect(jsonPath("$.totals.completedOrders").value(1))
                .andExpect(jsonPath("$.totals.totalRevenue").value(150))
                .andExpect(jsonPath("$.totals.averageCompletionHours").value(2.0));
    }

    @Test
    void shouldUseSnapshotCommissionAndFallbackForLegacyOrders() throws Exception {
        amy.setCommissionPercent(new BigDecimal("20.00"));
        userRepository.save(amy);
        saveReportOrders();
        jdbc.update("UPDATE service_orders SET commission_snapshotted = true, commission_percent = 10 WHERE responsible_id = ?", amy.getId());
        report(admin)
                .andExpect(jsonPath("$.mechanics[0].commissionPercent").value(10.00))
                .andExpect(jsonPath("$.mechanics[0].commissionAmount").value(8.00));
        jdbc.update("UPDATE service_orders SET commission_snapshotted = false, commission_percent = NULL WHERE responsible_id = ?", amy.getId());
        report(admin)
                .andExpect(jsonPath("$.mechanics[0].commissionPercent").value(20.00))
                .andExpect(jsonPath("$.mechanics[0].commissionAmount").value(16.00));
        report(amy)
                .andExpect(jsonPath("$.mechanics[0].commissionPercent").value(nullValue()))
                .andExpect(jsonPath("$.mechanics[0].commissionAmount").value(nullValue()));
    }

    @Test
    void shouldHideRevenueFromOperatorAndRestrictMechanicToOwnOrders() throws Exception {
        saveReportOrders();
        User operator = createUser("operator@test.com", Role.OPERADOR);

        assertHiddenRevenue(report(operator)
                .andExpect(jsonPath("$.mechanics.length()").value(3))
                .andExpect(jsonPath("$.totals.completedOrders").value(4))
                .andExpect(jsonPath("$.totals.averageCompletionHours").value(2.0)), 3);
        assertHiddenRevenue(report(amy)
                .andExpect(jsonPath("$.mechanics.length()").value(1))
                .andExpect(jsonPath("$.mechanics[0].mechanicId").value(amy.getId()))
                .andExpect(jsonPath("$.totals.completedOrders").value(2))
                .andExpect(jsonPath("$.totals.averageCompletionHours").value(1.1)), 1);
        assertHiddenRevenue(report(createUser("idle@test.com", Role.MECANICO))
                .andExpect(jsonPath("$.mechanics").isEmpty())
                .andExpect(jsonPath("$.totals.completedOrders").value(0))
                .andExpect(jsonPath("$.totals.averageCompletionHours").value(nullValue())), 0);
    }

    @Test
    void shouldExcludeOrdersWithoutApprovalFromAverage() throws Exception {
        saveReportOrders();
        jdbc.update("UPDATE service_orders SET approved_at = NULL, approved_by_user_id = NULL, approved_total = NULL WHERE responsible_id = ?", zed.getId());
        report(admin)
                .andExpect(jsonPath("$.mechanics[2].completedOrders").value(1))
                .andExpect(jsonPath("$.mechanics[2].averageCompletionHours").value(nullValue()))
                .andExpect(jsonPath("$.totals.completedOrders").value(4))
                .andExpect(jsonPath("$.totals.averageCompletionHours").value(1.4));
    }

    @Test
    void shouldReturnZeroTotalsForEmptyPeriod() throws Exception {
        report(admin)
                .andExpect(jsonPath("$.mechanics").isEmpty())
                .andExpect(jsonPath("$.totals.completedOrders").value(0))
                .andExpect(jsonPath("$.totals.laborRevenue").value(0.0))
                .andExpect(jsonPath("$.totals.partsRevenue").value(0.0))
                .andExpect(jsonPath("$.totals.totalRevenue").value(0.0))
                .andExpect(jsonPath("$.totals.averageCompletionHours").value(nullValue()));
    }

    @Test
    void shouldRoundHalfCentPerOrderAndSortEqualRevenueByName() throws Exception {
        saveOrder(zed, ServiceOrderStatus.COMPLETED, DAY.atTime(10, 0), 63, "0", "0.01", "0");
        saveOrder(amy, ServiceOrderStatus.COMPLETED, DAY.atTime(10, 0), 63, "0.01", "0.01", "0.01");
        saveOrder(amy, ServiceOrderStatus.COMPLETED, DAY.atTime(11, 0), 63, "0", "0", "0");
        saveOrder(amy, ServiceOrderStatus.COMPLETED, DAY.atTime(12, 0), 63, "10", "10", "20");

        report(admin)
                .andExpect(jsonPath("$.mechanics[0].mechanicId").value(amy.getId()))
                .andExpect(jsonPath("$.mechanics[0].completedOrders").value(3))
                .andExpect(jsonPath("$.mechanics[0].laborRevenue").value(0.01))
                .andExpect(jsonPath("$.mechanics[0].partsRevenue").value(0.00))
                .andExpect(jsonPath("$.mechanics[0].averageCompletionHours").value(1.1))
                .andExpect(jsonPath("$.mechanics[1].mechanicId").value(zed.getId()))
                .andExpect(jsonPath("$.totals.totalRevenue").value(0.02));
    }

    @Test
    void shouldValidatePeriodLikeRevenueReport() throws Exception {
        mockMvc.perform(authorized(get(PATH)).param("to", DAY.toString()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Data inicial é obrigatória"));
        mockMvc.perform(authorized(get(PATH)).param("from", DAY.toString()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Data final é obrigatória"));
        mockMvc.perform(authorized(get(PATH)).param("from", DAY.toString()).param("to", DAY.minusDays(1).toString()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("A data inicial não pode ser posterior à data final"));
        mockMvc.perform(authorized(get(PATH)).param("from", "10/03/2026").param("to", DAY.toString()))
                .andExpect(status().isBadRequest());
        mockMvc.perform(authorized(get(PATH)).param("from", "2000-01-01").param("to", DAY.toString()))
                .andExpect(status().isOk());
        mockMvc.perform(request()).andExpect(status().isUnauthorized());
    }

    @Test
    void shouldUseOneReportQueryRegardlessOfNumberOfMechanics() throws Exception {
        var statistics = entityManagerFactory.unwrap(SessionFactory.class).getStatistics();
        statistics.setStatisticsEnabled(true);
        try {
            saveOrder(amy, ServiceOrderStatus.COMPLETED, DAY.atTime(10, 0), 60, "20", "0", "0");
            statistics.clear();
            report(admin).andExpect(jsonPath("$.mechanics.length()").value(1));
            long queries = statistics.getPrepareStatementCount();
            assertThat(queries).isEqualTo(2);
            for (int i = 0; i < 4; i++) {
                User mechanic = createUser("extra" + i + "@test.com", Role.MECANICO);
                saveOrder(mechanic, ServiceOrderStatus.COMPLETED, DAY.atTime(10, 0), 60, "20", "0", "0");
            }
            statistics.clear();
            report(admin).andExpect(jsonPath("$.mechanics.length()").value(5));
            assertThat(statistics.getPrepareStatementCount()).isEqualTo(queries);
        } finally {
            statistics.setStatisticsEnabled(false);
        }
    }

    private void assertHiddenRevenue(ResultActions result, int rows) throws Exception {
        for (String field : new String[]{"laborRevenue", "partsRevenue", "totalRevenue"}) {
            result.andExpect(jsonPath("$.totals." + field).value(nullValue()));
            for (int i = 0; i < rows; i++) {
                result.andExpect(jsonPath("$.mechanics[" + i + "]." + field).value(nullValue()));
            }
        }
    }

    private void saveReportOrders() {
        saveOrder(amy, ServiceOrderStatus.COMPLETED, DAY.atStartOfDay(), 60, "80", "40", "30");
        saveOrder(amy, ServiceOrderStatus.COMPLETED, DAY.plusDays(1).atTime(23, 59, 59, 999_000_000),
                66, "20.01", "10.00", "0.01");
        saveOrder(null, ServiceOrderStatus.COMPLETED, DAY.atTime(10, 0), 120, "0", "20", "0");
        saveOrder(zed, ServiceOrderStatus.COMPLETED, DAY.atTime(10, 0), 234, "20", "0", "0");
    }

    private void saveOrder(User responsible, ServiceOrderStatus status, LocalDateTime completedAt, int minutes,
            String services, String parts, String discount) {
        BigDecimal labor = new BigDecimal(services);
        BigDecimal materials = new BigDecimal(parts);
        BigDecimal reduction = new BigDecimal(discount);
        ServiceOrder order = ServiceOrder.builder().client(client).vehicle(vehicle).user(admin)
                .responsible(responsible).status(status).completedAt(completedAt)
                .servicesAmount(labor).partsAmount(materials).discountAmount(reduction)
                .totalAmount(labor.add(materials).subtract(reduction)).build();
        if (labor.signum() > 0) {
            order.getItems().add(item(order, ServiceOrderItemType.SERVICE, labor));
        }
        if (materials.signum() > 0) {
            order.getItems().add(item(order, ServiceOrderItemType.PART, materials));
        }
        order = serviceOrderRepository.save(order);
        if (completedAt != null) {
            jdbc.update("UPDATE service_orders SET created_at = ?, approved_at = ?, approved_by_user_id = user_id, approved_total = total_amount WHERE id = ?", completedAt.minusMinutes(minutes + 60), completedAt.minusMinutes(minutes),
                    order.getId());
        }
    }

    private ServiceOrderItem item(ServiceOrder order, ServiceOrderItemType type, BigDecimal price) {
        return ServiceOrderItem.builder().serviceOrder(order).type(type).description(type.name())
                .unitPrice(price).build();
    }

    private ResultActions report(User viewer) throws Exception {
        return mockMvc.perform(request().header("Authorization", bearer(viewer))).andExpect(status().isOk());
    }

    private MockHttpServletRequestBuilder request() {
        return get(PATH).param("from", DAY.toString()).param("to", DAY.plusDays(1).toString());
    }
}
