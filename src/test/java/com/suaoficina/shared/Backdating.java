package com.suaoficina.shared;

import org.springframework.jdbc.core.JdbcTemplate;

import java.time.LocalDateTime;

public final class Backdating {

    private Backdating() {
    }

    public static void createdAt(JdbcTemplate jdbcTemplate, String table, Long id, LocalDateTime createdAt) {
        jdbcTemplate.update("UPDATE " + table + " SET created_at = ? WHERE id = ?", createdAt, id);
    }
}
