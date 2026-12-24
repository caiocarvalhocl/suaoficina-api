package com.suaoficina.postgres;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import java.util.List;

import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;

class SalePostgresTest extends PostgresQueryTest {
    @Test
    @DisplayName("deve filtrar vendas e usar a data local nos relatórios do PostgreSQL")
    void shouldFilterAndReportSales() throws Exception {
        jdbc.execute("""
                INSERT INTO products (id, name, sale_price, stock_quantity, minimum_stock, unit, active, created_at)
                VALUES (11, 'Filtro', 25, 10, 0, 'UN', true, '2026-03-01');
                INSERT INTO sales (id, status, customer_name, discount_amount, subtotal_amount, total_amount, user_id, created_at)
                VALUES
                    (21, 'COMPLETED', 'Avulso', 5, 50, 45, 1, '2026-03-31 23:59:59.999999'),
                    (22, 'COMPLETED', 'Outro', 0, 25, 25, 1, '2026-04-01 00:00:00'),
                    (23, 'CANCELLED', 'Avulso', 0, 25, 25, 1, '2026-03-20');
                INSERT INTO sale_items (sale_id, product_id, description, unit_price, quantity, line_total)
                VALUES (21, 11, 'Filtro antigo', 25, 2, 50);
                INSERT INTO sale_payments (sale_id, method, amount, paid_at)
                VALUES (21, 'PIX', 45, '2026-03-31 23:59:59.999999');
                """);
        assertRows("/sales", List.of(22, 21, 23));
        assertRows("/sales", List.of(21), "search", "FILTRO", "status", "COMPLETED",
                "createdFrom", "2026-03-01", "createdTo", "2026-03-31");
        assertRows("/sales", List.of(21, 23), "search", "AVULSO");
        assertRows("/sales", List.of(), "clientId", "999");
        list("/reports/revenue", "startDate", "2026-03-01", "endDate", "2026-03-31")
                .andExpect(jsonPath("$.salesCount").value(1)).andExpect(jsonPath("$.salesRevenue").value(45))
                .andExpect(jsonPath("$.combinedRevenue").value(45));
        list("/reports/receipts", "startDate", "2026-03-31", "endDate", "2026-03-31")
                .andExpect(jsonPath("$.salesTotal").value(45)).andExpect(jsonPath("$.totalReceived").value(45));
    }
}
