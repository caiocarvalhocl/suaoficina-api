package com.suaoficina.postgres;

import com.suaoficina.serviceorder.ServiceOrderRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.time.LocalDateTime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;

class MechanicReportPostgresTest extends PostgresQueryTest {

    @Autowired
    private ServiceOrderRepository serviceOrderRepository;

    @BeforeEach
    void saveOrders() {
        jdbc.execute("""
                INSERT INTO clients (id, name) VALUES (11, 'Cliente');
                INSERT INTO vehicles (id, client_id, license_plate, brand, model)
                VALUES (11, 11, 'ABC1234', 'Honda', 'CG');
                INSERT INTO users (id, name, email, password_hash, role)
                VALUES (11, 'Amy', 'amy@test.com', '!', 'MECANICO'),
                       (12, 'Zed', 'zed@test.com', '!', 'MECANICO');
                INSERT INTO service_orders (id, client_id, vehicle_id, user_id, responsible_id, status,
                    services_amount, parts_amount, discount_amount, total_amount, created_at, completed_at)
                VALUES
                    (11, 11, 11, 1, 11, 'COMPLETED', 100, 50, 30, 120, '2026-02-28 22:57:00', '2026-03-01 00:00:00'),
                    (12, 11, 11, 1, 11, 'COMPLETED', 0.01, 0.01, 0.01, 0.01, '2026-03-31 22:56:59.999999', '2026-03-31 23:59:59.999999'),
                    (13, 11, 11, 1, null, 'COMPLETED', 0, 20, 0, 20, '2026-03-01 10:00:00', '2026-03-01 12:00:00'),
                    (14, 11, 11, 1, 12, 'COMPLETED', 0, 0, 0, 0, '2026-03-01 10:00:00', '2026-03-01 11:00:00'),
                    (15, 11, 11, 1, 11, 'COMPLETED', 100, 0, 0, 100, '2026-03-31 23:00:00', '2026-04-01 00:00:00'),
                    (16, 11, 11, 1, 11, 'CANCELLED', 100, 0, 0, 100, '2026-03-01 10:00:00', '2026-03-01 11:00:00');
                UPDATE service_orders SET approved_at = created_at, approved_by_user_id = 1, approved_total = total_amount WHERE id IN (11, 12, 13, 14);
                INSERT INTO service_order_items (service_order_id, type, description, unit_price, total_price)
                VALUES (11, 'SERVICE', 'Labor', 100, 100), (11, 'PART', 'Part', 50, 50),
                       (12, 'SERVICE', 'Labor', 0.01, 0.01), (12, 'PART', 'Part', 0.01, 0.01),
                       (13, 'PART', 'Part', 20, 20)
                """);
    }

    @Test
    void shouldSumCommissionUsingDifferentHistoricalPercentages() throws Exception {
        jdbc.update("UPDATE users SET commission_percent = 50 WHERE id = 11");
        jdbc.update("UPDATE service_orders SET commission_snapshotted = true, commission_percent = 10 WHERE id = 11");
        list("/reports/mechanics", "from", "2026-03-01", "to", "2026-03-31")
                .andExpect(jsonPath("$.mechanics[0].commissionPercent").value(nullValue()))
                .andExpect(jsonPath("$.mechanics[0].commissionAmount").value(8.01));
        jdbc.update("UPDATE service_orders SET commission_snapshotted = true, commission_percent = NULL WHERE id = 12");
        list("/reports/mechanics", "from", "2026-03-01", "to", "2026-03-31")
                .andExpect(jsonPath("$.mechanics[0].commissionAmount").value(8.00));
    }

    @Test
    void shouldAggregateRevenueAndCompletionTimeWithNullableResponsibleFilter() throws Exception {
        list("/reports/mechanics", "from", "2026-03-01", "to", "2026-03-31")
                .andExpect(jsonPath("$.mechanics.length()").value(3))
                .andExpect(jsonPath("$.mechanics[0].mechanicId").value(11))
                .andExpect(jsonPath("$.mechanics[0].completedOrders").value(2))
                .andExpect(jsonPath("$.mechanics[0].laborRevenue").value(80.01))
                .andExpect(jsonPath("$.mechanics[0].partsRevenue").value(40.00))
                .andExpect(jsonPath("$.mechanics[0].averageCompletionHours").value(1.1))
                .andExpect(jsonPath("$.mechanics[1].mechanicId").value(nullValue()))
                .andExpect(jsonPath("$.totals.completedOrders").value(4))
                .andExpect(jsonPath("$.totals.totalRevenue").value(140.01))
                .andExpect(jsonPath("$.totals.averageCompletionHours").value(1.3));

        var groups = serviceOrderRepository.productivityOfCompletedBetween(
                LocalDateTime.of(2026, 3, 1, 0, 0), LocalDateTime.of(2026, 4, 1, 0, 0), 11L);
        assertThat(groups).hasSize(1);
        assertThat(groups.getFirst().getMechanicId()).isEqualTo(11L);
        assertThat(groups.getFirst().getCompletedOrders()).isEqualTo(2L);
        assertThat(groups.getFirst().getCompletionSeconds()).isEqualByComparingTo("7560");
    }
}
