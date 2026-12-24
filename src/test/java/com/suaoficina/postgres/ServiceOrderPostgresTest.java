package com.suaoficina.postgres;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.util.List;

import static org.hamcrest.Matchers.contains;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;

class ServiceOrderPostgresTest extends PostgresQueryTest {

    private static final String PATH = "/service-orders";

    @BeforeEach
    void saveOrders() {
        jdbc.execute("""
                INSERT INTO clients (id, name) VALUES (11, 'Bruno'), (12, 'Ana');
                INSERT INTO vehicles (id, client_id, license_plate, brand, model)
                VALUES (11, 11, 'BBB2222', 'Honda', 'CG'), (12, 12, 'AAA1111', 'Yamaha', 'Fazer');
                INSERT INTO users (id, name, email, password_hash, role)
                VALUES (11, 'Zed', 'zed@test.com', '!', 'MECANICO'), (12, 'Amy', 'amy@test.com', '!', 'MECANICO');
                INSERT INTO products (id, name, sale_price) VALUES (11, 'Oil', 10), (12, 'Filter', 20);
                INSERT INTO service_orders (id, client_id, vehicle_id, user_id, responsible_id, status,
                    total_amount, created_at, completed_at)
                VALUES
                    (11, 11, 11, 1, 11, 'COMPLETED', 100, '2026-02-28 23:59:59.999999', '2026-03-01 00:00:00'),
                    (12, 11, 11, 1, 12, 'COMPLETED', 200, '2026-03-01 00:00:00', '2026-03-31 23:59:59.999999'),
                    (13, 12, 12, 1, null, 'COMPLETED', 150, '2026-03-31 23:59:59.999999', '2026-04-01 00:00:00'),
                    (14, 12, 12, 1, 12, 'OPEN', 50, '2026-04-01 00:00:00', null);
                INSERT INTO service_order_items (service_order_id, type, product_id, description, unit_price, total_price)
                VALUES (11, 'PART', 11, 'Oil', 10, 10), (12, 'PART', 11, 'Oil', 10, 10),
                       (12, 'PART', 11, 'Oil', 10, 10), (13, 'PART', 12, 'Filter', 20, 20);
                INSERT INTO payments (service_order_id, amount, method, paid_at, user_id)
                VALUES (12, 50, 'PIX', '2026-03-31', 1), (13, 150, 'CASH', '2026-04-01', 1);
                INSERT INTO payments (service_order_id, amount, method, paid_at, user_id,
                    reversed_at, reversed_by_user_id, reversal_reason)
                VALUES (11, 100, 'CARD', '2026-03-01', 1, '2026-03-02', 1, 'Correction');
                INSERT INTO service_order_cancellation_requests (service_order_id, reason, requested_by_user_id, requested_at)
                VALUES (14, 'Requested', 1, '2026-04-01');
                INSERT INTO service_order_cancellation_requests (service_order_id, reason, requested_by_user_id,
                    requested_at, status, decided_at, decided_by_user_id)
                VALUES (12, 'Denied', 1, '2026-03-01', 'DENIED', '2026-03-02', 1)
                """);
    }

    @Test
    void shouldPersistLinkDecisionAndCompletionNotification() throws Exception {
        jdbc.update("UPDATE service_orders SET approved_at = CURRENT_TIMESTAMP, approved_total = total_amount WHERE id = 14");
        jdbc.update("INSERT INTO service_order_decisions (service_order_id, decision, decided_at, total_amount, channel) VALUES (14, 'APPROVED', CURRENT_TIMESTAMP, 50, 'LINK')");
        jdbc.update("INSERT INTO service_order_notifications (service_order_id, type, status, sent_at, created_at) VALUES (11, 'ORDER_COMPLETED', 'SENT', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)");
        jdbc.update("INSERT INTO quote_links (service_order_id, created_by_user_id, token_hash, created_at, expires_at, snapshot) VALUES (14, 1, ?, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP + INTERVAL '7 days', '{}')", "a".repeat(64));
        org.assertj.core.api.Assertions.assertThat(jdbc.queryForObject("SELECT email_notifications FROM clients WHERE id = 11", Boolean.class)).isTrue();
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> jdbc.update("INSERT INTO quote_links (service_order_id, created_by_user_id, token_hash, created_at, expires_at, snapshot) VALUES (14, 1, ?, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP + INTERVAL '7 days', '{}')", "a".repeat(64)))
                .isInstanceOf(org.springframework.dao.DataIntegrityViolationException.class);
        list(PATH, "status", "COMPLETED", "sort", "id,asc")
                .andExpect(jsonPath("$.content[0].completionNotifiedAt").isNotEmpty())
                .andExpect(jsonPath("$.content[1].completionNotifiedAt").isEmpty());
    }

    @Test
    void shouldReadAddendumFieldsAndLegacyDefaults() throws Exception {
        jdbc.update("UPDATE service_orders SET approved_at = CURRENT_TIMESTAMP, approved_total = total_amount WHERE id = 14");
        jdbc.update("INSERT INTO service_order_items (service_order_id, type, description, unit_price, total_price, pending_approval) VALUES (14, 'SERVICE', 'Extra', 25, 25, true)");
        jdbc.update("INSERT INTO service_order_decisions (service_order_id, decision, decided_at, total_amount, channel) VALUES (14, 'APPROVED', CURRENT_TIMESTAMP, 50, 'LINK')");
        org.assertj.core.api.Assertions.assertThat(jdbc.queryForObject(
                "SELECT pending_approval FROM service_order_items WHERE service_order_id = 11", Boolean.class)).isFalse();
        org.assertj.core.api.Assertions.assertThat(jdbc.queryForObject(
                "SELECT scope FROM service_order_decisions WHERE service_order_id = 14", String.class)).isEqualTo("ORDER");
        list(PATH, "status", "OPEN")
                .andExpect(jsonPath("$.content[0].hasPendingAddendum").value(true))
                .andExpect(jsonPath("$.content[0].pendingAddendumTotal").value(25))
                .andExpect(jsonPath("$.content[0].items[0].pendingApproval").value(true));
    }

    @Test
    void shouldEnforcePaymentIdempotencyUniquenessPerOrder() {
        String insert = """
                INSERT INTO payments (service_order_id, amount, method, paid_at, user_id, idempotency_key)
                VALUES (?, 1, 'PIX', '2026-04-01', 1, ?)
                """;
        jdbc.update(insert, 11L, "shared_key");
        jdbc.update(insert, 12L, "shared_key");
        jdbc.update(insert, 11L, null);
        jdbc.update(insert, 11L, null);
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> jdbc.update(insert, 11L, "shared_key"))
                .isInstanceOf(org.springframework.dao.DataIntegrityViolationException.class);
    }

    @Test
    @DisplayName("deve filtrar periodos de abertura e conclusao incluindo os limites")
    void shouldFilterPeriods() throws Exception {
        assertRows(PATH, List.of(13, 12), "createdFrom", "2026-03-01", "createdTo", "2026-03-31");
        assertRows(PATH, List.of(14, 13, 12), "createdFrom", "2026-03-01");
        assertRows(PATH, List.of(12, 11), "createdTo", "2026-03-01");
        assertRows(PATH, List.of(12, 11), "completedFrom", "2026-03-01", "completedTo", "2026-03-31");
        assertRows(PATH, List.of(13, 12, 11), "completedFrom", "2026-03-01");
        assertRows(PATH, List.of(11), "completedTo", "2026-03-01");
        assertRows(PATH, List.of(12), "createdFrom", "2026-03-01", "completedTo", "2026-03-31");
        assertRows(PATH, List.of(), "createdFrom", "2025-01-01", "createdTo", "2025-01-31");
    }

    @Test
    @DisplayName("deve filtrar relacionamentos, status, pagamento e cancelamento")
    void shouldFilterOrders() throws Exception {
        assertRows(PATH, List.of(12, 11), "clientId", "11");
        assertRows(PATH, List.of(14, 13), "vehicleId", "12");
        assertRows(PATH, List.of(12, 11), "productId", "11");
        assertRows(PATH, List.of(14, 12), "responsibleId", "12");
        assertRows(PATH, List.of(14, 13), "search", "AAA-1111");
        assertRows(PATH, List.of(14), "status", "OPEN");
        assertRows(PATH, List.of(13, 12, 11), "status", "COMPLETED");
        assertRows(PATH, List.of(11), "paymentStatus", "UNPAID");
        assertRows(PATH, List.of(12), "paymentStatus", "PARTIAL");
        assertRows(PATH, List.of(13), "paymentStatus", "PAID");
        assertRows(PATH, List.of(14), "cancellationRequested", "true");
        assertRows(PATH, List.of(13, 12, 11), "cancellationRequested", "false");
        assertRows(PATH, List.of(12), "clientId", "11", "vehicleId", "11", "productId", "11",
                "responsibleId", "12", "status", "COMPLETED", "paymentStatus", "PARTIAL",
                "cancellationRequested", "false", "createdFrom", "2026-03-01", "createdTo", "2026-03-31",
                "completedFrom", "2026-03-01", "completedTo", "2026-03-31", "search", "bruno");
        assertRows(PATH, List.of(), "status", "OPEN", "paymentStatus", "UNPAID");
        assertRows(PATH, List.of(), "clientId", "999");
    }

    @Test
    void shouldFilterApprovedOrdersWithAdvanceAndPendingAddendum() throws Exception {
        jdbc.update("UPDATE service_orders SET approved_at = created_at, approved_by_user_id = 1, approved_total = 50, total_amount = 70 WHERE id = 14");
        jdbc.update("INSERT INTO service_order_items (service_order_id, type, description, unit_price, total_price, pending_approval) VALUES (14, 'SERVICE', 'Extra', 20, 20, true)");
        jdbc.update("INSERT INTO payments (service_order_id, amount, method, paid_at, user_id) VALUES (14, 50, 'CREDIT_CARD', CURRENT_TIMESTAMP, 1)");
        assertRows(PATH, List.of(14), "status", "OPEN", "paymentStatus", "PAID");
        list(PATH, "status", "OPEN")
                .andExpect(jsonPath("$.content[0].remainingAmount").value(0))
                .andExpect(jsonPath("$.content[0].paymentStatus").value("PAID"));
    }

    @ParameterizedTest
    @CsvSource({
            "id, 11 12 13 14, 14 13 12 11",
            "createdAt, 11 12 13 14, 14 13 12 11",
            "completedAt, 11 12 13 14, 13 12 11 14",
            "status, 11 12 13 14, 14 13 12 11",
            "totalAmount, 14 11 13 12, 12 13 11 14",
            "client.name, 13 14 11 12, 12 11 14 13",
            "vehicle.licensePlate, 13 14 11 12, 12 11 14 13",
            "vehicle.model, 11 12 13 14, 14 13 12 11",
            "responsible.name, 12 14 11 13, 11 14 12 13"
    })
    @DisplayName("deve ordenar todas as colunas nos dois sentidos")
    void shouldSortOrders(String field, String ascending, String descending) throws Exception {
        assertSort(PATH, field, ascending, descending);
    }

    @Test
    @DisplayName("deve paginar por produto e ordenar a consulta de ordens por veiculo")
    void shouldPaginateOrders() throws Exception {
        list(PATH, "productId", "11", "sort", "totalAmount,desc", "size", "1", "page", "1")
                .andExpect(jsonPath("$.totalElements").value(2))
                .andExpect(jsonPath("$.content[*].id", contains(11)));
        assertSort(PATH + "/vehicle/11", "totalAmount", "11 12", "12 11");
    }
}
