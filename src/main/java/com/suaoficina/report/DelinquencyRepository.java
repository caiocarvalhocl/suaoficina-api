package com.suaoficina.report;

import com.suaoficina.exception.InvalidSortException;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.Map;
import java.util.stream.Collectors;

@Repository
@RequiredArgsConstructor
public class DelinquencyRepository {

    private static final String FILTERED = """
            WITH debts AS (
                SELECT o.id AS order_id, c.id AS client_id, c.name AS client_name,
                       c.phone AS client_phone, v.license_plate AS vehicle_plate,
                       o.total_amount, COALESCE(SUM(p.amount), 0) AS paid_amount,
                       o.total_amount - COALESCE(SUM(p.amount), 0) AS balance,
                       o.completed_at
                FROM service_orders o
                JOIN clients c ON c.id = o.client_id
                JOIN vehicles v ON v.id = o.vehicle_id
                LEFT JOIN payments p ON p.service_order_id = o.id AND p.reversed_at IS NULL
                WHERE o.status = 'COMPLETED' AND o.completed_at < :completionEnd
                    AND (LOWER(c.name) LIKE :search OR LOWER(COALESCE(c.phone, '')) LIKE :search
                         OR LOWER(v.license_plate) LIKE :search OR CAST(o.id AS varchar) LIKE :search)
                GROUP BY o.id, c.id, c.name, c.phone, v.license_plate, o.total_amount, o.completed_at
                HAVING o.total_amount > COALESCE(SUM(p.amount), 0)
            )
            """;

    private static final Map<String, String> SORT_COLUMNS = Map.of(
            "orderId", "order_id", "clientName", "client_name", "balance", "balance",
            "totalAmount", "total_amount", "paidAmount", "paid_amount",
            "completedAt", "completed_at", "daysSinceCompletion", "CAST(completed_at AS date)");

    private final NamedParameterJdbcTemplate jdbc;

    public DelinquencyResponse find(String search, int minDays, LocalDate today, Pageable pageable) {
        String orderBy = pageable.getSort().stream().map(order -> {
            String column = SORT_COLUMNS.get(order.getProperty());
            if (column == null) {
                throw new InvalidSortException(order.getProperty());
            }
            boolean descending = order.isDescending();
            if (order.getProperty().equals("daysSinceCompletion")) {
                descending = !descending;
            }
            return column + (descending ? " DESC" : " ASC");
        }).collect(Collectors.joining(", "));
        if (orderBy.isEmpty()) {
            orderBy = "balance DESC";
        }

        var parameters = Map.of("completionEnd", today.minusDays(minDays).plusDays(1).atStartOfDay(),
                "search", "%" + search + "%", "limit", pageable.getPageSize(), "offset", pageable.getOffset());
        Totals totals = jdbc.queryForObject(FILTERED + """
                SELECT COUNT(*) AS order_count, COUNT(DISTINCT client_id) AS client_count,
                       COALESCE(SUM(balance), 0) AS total_balance FROM debts
                """, parameters, (rs, row) -> new Totals(rs.getLong("order_count"),
                rs.getLong("client_count"), rs.getBigDecimal("total_balance").setScale(2)));
        var rows = jdbc.query(FILTERED + "SELECT * FROM debts ORDER BY " + orderBy
                        + ", order_id ASC LIMIT :limit OFFSET :offset", parameters, (rs, row) -> {
            LocalDateTime completedAt = rs.getObject("completed_at", LocalDateTime.class);
            return new DelinquencyRow(rs.getLong("order_id"), rs.getLong("client_id"),
                    rs.getString("client_name"), rs.getString("client_phone"), rs.getString("vehicle_plate"),
                    rs.getBigDecimal("total_amount").setScale(2), rs.getBigDecimal("paid_amount").setScale(2),
                    rs.getBigDecimal("balance").setScale(2), completedAt,
                    ChronoUnit.DAYS.between(completedAt.toLocalDate(), today));
        });
        return DelinquencyResponse.of(new PageImpl<>(rows, pageable, totals.orderCount()),
                totals.totalBalance(), totals.clientCount());
    }

    private record Totals(long orderCount, long clientCount, BigDecimal totalBalance) {}
}
