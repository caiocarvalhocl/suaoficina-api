package com.suaoficina.postgres;

import com.suaoficina.auth.JwtService;
import com.suaoficina.user.Role;
import com.suaoficina.user.User;
import com.suaoficina.user.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import java.util.Arrays;
import java.util.List;

import static org.hamcrest.Matchers.contains;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("postgres-test")
@Import(PostgresTestConfiguration.class)
abstract class PostgresQueryTest {

    @Autowired
    protected JdbcTemplate jdbc;

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Autowired
    private JwtService jwtService;

    private User admin;

    @BeforeEach
    void resetDatabase() {
        jdbc.execute("""
                TRUNCATE payables, suppliers, service_catalog_items, fiscal_documents, fiscal_sequences, quote_links, service_order_notifications, payment_reversal_requests, payments, service_order_cancellation_requests, service_order_decisions,
                    stock_movements, sale_items, sale_payments, sales, service_order_items, service_orders, products, categories,
                    vehicles, clients, password_reset_tokens, refresh_tokens, totp_recovery_codes, audit_events, users RESTART IDENTITY
                """);
        admin = userRepository.save(User.builder().name("Admin").email("admin@test.com")
                .passwordHash(passwordEncoder.encode("secret123")).role(Role.ADMIN).active(true).build());
        jdbc.update("UPDATE users SET created_at = TIMESTAMP '2026-02-28 23:59:59' WHERE id = ?", admin.getId());
    }

    protected ResultActions list(String path, String... params) throws Exception {
        var request = get(path).header("Authorization", "Bearer " + jwtService.generateToken(admin));
        for (int i = 0; i < params.length; i += 2) {
            request.param(params[i], params[i + 1]);
        }
        return mockMvc.perform(request).andExpect(status().isOk());
    }

    protected void assertRows(String path, List<Integer> ids, String... params) throws Exception {
        var result = list(path, params).andExpect(jsonPath("$.totalElements").value(ids.size()));
        if (ids.isEmpty()) {
            result.andExpect(jsonPath("$.content").isEmpty());
            return;
        }
        result.andExpect(jsonPath("$.content[*].id", contains(ids.toArray())));
    }

    protected void assertSort(String path, String field, String ascending, String descending) throws Exception {
        assertRows(path, ids(ascending), "sort", field + ",asc");
        assertRows(path, ids(descending), "sort", field + ",desc");
    }

    private List<Integer> ids(String values) {
        return Arrays.stream(values.split(" ")).map(Integer::valueOf).toList();
    }
}
