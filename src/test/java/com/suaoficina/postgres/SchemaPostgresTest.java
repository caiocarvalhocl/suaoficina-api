package com.suaoficina.postgres;

import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class SchemaPostgresTest extends PostgresQueryTest {

    @Autowired
    private Flyway flyway;

    @Test
    @DisplayName("deve validar o schema e aplicar todas as migrations no PostgreSQL 16")
    void shouldApplyMigrations() {
        assertThat(jdbc.queryForObject("SHOW server_version_num", Integer.class)).isBetween(160000, 169999);
        assertThat(jdbc.queryForObject("SHOW TimeZone", String.class)).isEqualTo("America/Sao_Paulo");
        assertThat(flyway.info().applied())
                .extracting(migration -> migration.getVersion().getVersion())
                .contains("1", "2", "3", "4", "5", "6", "7", "8", "9", "10", "11", "12", "13", "14", "15", "16", "17", "18", "19", "20", "21", "22", "23", "24", "25", "26", "27");
        assertThat(flyway.info().pending()).isEmpty();
    }

    @Test
    void shouldHaveAddendumSchema() {
        assertThat(jdbc.queryForObject("""
                SELECT count(*) FROM information_schema.columns
                WHERE table_name = 'service_order_items' AND column_name = 'pending_approval'
                  AND is_nullable = 'NO' AND column_default = 'false'
                """, Integer.class)).isEqualTo(1);
        assertThat(jdbc.queryForObject("""
                SELECT count(*) FROM information_schema.columns
                WHERE table_name = 'service_order_decisions' AND column_name = 'scope'
                  AND is_nullable = 'NO' AND column_default LIKE '%ORDER%'
                """, Integer.class)).isEqualTo(1);
    }

    @Test
    void shouldHaveFiscalSchema() {
        assertThat(jdbc.queryForObject("SELECT count(*) FROM information_schema.columns WHERE table_name = 'fiscal_documents' AND column_name IN ('service_order_id', 'sale_id') AND is_nullable = 'YES'",
                Integer.class)).isEqualTo(2);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM pg_constraint WHERE conname = 'ck_fiscal_documents_source' AND contype = 'c'",
                Integer.class)).isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM pg_indexes WHERE indexname = 'uq_fiscal_documents_sale_authorized'",
                Integer.class)).isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM information_schema.columns WHERE table_name = 'stock_movements' AND column_name IN ('cost_price_before', 'cost_price_after') AND is_nullable = 'YES'",
                Integer.class)).isEqualTo(2);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM information_schema.columns WHERE table_name = 'fiscal_documents'",
                Integer.class)).isEqualTo(18);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM information_schema.columns WHERE table_name = 'fiscal_sequences'",
                Integer.class)).isEqualTo(3);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM pg_indexes WHERE indexname = 'uq_fiscal_documents_authorized'",
                Integer.class)).isEqualTo(1);
        assertThat(jdbc.queryForObject("""
                SELECT count(*) FROM information_schema.columns WHERE table_name = 'clients'
                AND column_name IN ('state_registration','icms_taxpayer_indicator','street','number','complement','district','city_code')
                """, Integer.class)).isEqualTo(7);
        assertThat(jdbc.queryForObject("""
                SELECT count(*) FROM information_schema.columns WHERE table_name = 'products'
                AND column_name IN ('ncm','cest','origin','cfop','icms_code','pis_cst','cofins_cst','commercial_unit')
                """, Integer.class)).isEqualTo(8);
        jdbc.update("INSERT INTO workshop_settings (id, name, iss_rate) VALUES (1, 'Oficina', 2.1234)");
        try {
            assertThat(jdbc.queryForObject("SELECT mei FROM workshop_settings WHERE id = 1", Boolean.class)).isFalse();
            assertThat(jdbc.queryForObject("SELECT iss_rate FROM workshop_settings WHERE id = 1", java.math.BigDecimal.class))
                    .isEqualByComparingTo("2.1234");
        } finally {
            jdbc.update("DELETE FROM workshop_settings");
        }
    }

    @Test
    void shouldHavePasswordRecoverySchema() {
        assertThat(jdbc.queryForObject("""
                SELECT count(*) FROM information_schema.columns
                WHERE table_name = 'users' AND column_name IN ('must_change_password', 'password_expires_at')
                """, Integer.class)).isEqualTo(2);
        assertThat(jdbc.queryForObject("""
                SELECT count(*) FROM information_schema.columns WHERE table_name = 'password_reset_tokens'
                """, Integer.class)).isEqualTo(6);
        assertThat(jdbc.queryForObject("""
                SELECT count(*) FROM pg_indexes WHERE tablename = 'password_reset_tokens'
                """, Integer.class)).isGreaterThanOrEqualTo(3);
    }

    @Test
    void shouldEnforceResetTokenConstraintsAndUserDefaults() {
        Long userId = jdbc.queryForObject("SELECT id FROM users WHERE email = 'admin@test.com'", Long.class);
        assertThat(jdbc.queryForObject("SELECT must_change_password FROM users WHERE id = ?",
                Boolean.class, userId)).isFalse();
        assertThat(jdbc.queryForObject("SELECT password_expires_at FROM users WHERE id = ?",
                java.time.LocalDateTime.class, userId)).isNull();
        String insert = """
                INSERT INTO password_reset_tokens (user_id, token_hash, expires_at, created_at)
                VALUES (?, ?, CURRENT_TIMESTAMP + INTERVAL '30 minutes', CURRENT_TIMESTAMP)
                """;
        String hash = "a".repeat(64);
        jdbc.update(insert, userId, hash);
        assertThatThrownBy(() -> jdbc.update(insert, userId, hash))
                .isInstanceOf(DataIntegrityViolationException.class);
        assertThatThrownBy(() -> jdbc.update(insert, -1L, "b".repeat(64)))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void shouldHaveTwoFactorAndAuditSchema() {
        Long userId = jdbc.queryForObject("SELECT id FROM users WHERE email = 'admin@test.com'", Long.class);
        assertThat(jdbc.queryForObject("SELECT totp_enabled FROM users WHERE id = ?", Boolean.class, userId)).isFalse();
        assertThat(jdbc.queryForObject("SELECT totp_secret_encrypted FROM users WHERE id = ?", String.class, userId)).isNull();
        assertThat(jdbc.queryForObject("SELECT totp_last_step FROM users WHERE id = ?", Long.class, userId)).isNull();
        jdbc.update("INSERT INTO totp_recovery_codes (user_id, code_hash, created_at) VALUES (?, 'hash', CURRENT_TIMESTAMP)", userId);
        assertThatThrownBy(() -> jdbc.update("INSERT INTO totp_recovery_codes (user_id, code_hash, created_at) VALUES (-1, 'hash', CURRENT_TIMESTAMP)"))
                .isInstanceOf(DataIntegrityViolationException.class);
        jdbc.update("INSERT INTO audit_events (occurred_at, event, actor_user_id, details) VALUES (CURRENT_TIMESTAMP, 'TEST', ?, '')", userId);
        jdbc.update("DELETE FROM users WHERE id = ?", userId);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM totp_recovery_codes", Integer.class)).isZero();
        assertThat(jdbc.queryForObject("SELECT count(*) FROM audit_events WHERE actor_user_id = ?", Integer.class, userId)).isEqualTo(1);
    }

    @Test
    void shouldFilterAuditEventsOnPostgres() throws Exception {
        Long actorId = jdbc.queryForObject("SELECT id FROM users WHERE email = 'admin@test.com'", Long.class);
        jdbc.update("INSERT INTO audit_events (occurred_at, event, actor_user_id, details) VALUES (TIMESTAMP '2026-03-01 23:59:59', 'FILTER_TEST', ?, '')", actorId);
        jdbc.update("INSERT INTO audit_events (occurred_at, event, actor_user_id, details) VALUES (TIMESTAMP '2026-03-02 00:00:00', 'FILTER_TEST', ?, '')", actorId);
        list("/audit-events", "event", "FILTER_TEST", "actorId", actorId.toString(),
                "from", "2026-03-01", "to", "2026-03-01", "size", "1")
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath("$.totalElements").value(1))
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath("$.content[0].actorName").value("Admin"));
    }

    @Test
    void shouldEnforceWorkshopSingleton() {
        jdbc.update("INSERT INTO workshop_settings (id, name) VALUES (1, 'Oficina')");
        try {
            assertThatThrownBy(() -> jdbc.update("INSERT INTO workshop_settings (id, name) VALUES (2, 'Outra')"))
                    .isInstanceOf(DataIntegrityViolationException.class);
            assertThatThrownBy(() -> jdbc.update("INSERT INTO workshop_settings (id, name) VALUES (1, 'Outra')"))
                    .isInstanceOf(DataIntegrityViolationException.class);
        } finally {
            jdbc.update("DELETE FROM workshop_settings");
        }
    }
}
