package com.suaoficina.postgres;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.util.List;

import static org.hamcrest.Matchers.contains;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;

class UserPostgresTest extends PostgresQueryTest {

    private static final String PATH = "/users";

    @BeforeEach
    void saveUsers() {
        jdbc.execute("""
                INSERT INTO users (id, name, email, password_hash, role, active, created_at)
                VALUES
                    (11, 'Bruno', 'bruno@test.com', '!', 'OPERADOR', true, '2026-03-01 00:00:00'),
                    (12, 'Ana', 'ana@test.com', '!', 'MECANICO', false, '2026-03-31 23:59:59.999999'),
                    (13, 'Carla', 'carla@test.com', '!', 'OPERADOR', true, '2026-04-01 00:00:00')
                """);
    }

    @Test
    @DisplayName("deve filtrar por perfil, cadastro, busca e situacao")
    void shouldFilterUsers() throws Exception {
        assertRows(PATH, List.of(1), "role", "ADMIN");
        assertRows(PATH, List.of(12), "role", "MECANICO");
        assertRows(PATH, List.of(11, 13), "role", "OPERADOR");
        assertRows(PATH, List.of(12, 11), "createdFrom", "2026-03-01", "createdTo", "2026-03-31");
        assertRows(PATH, List.of(12, 11, 13), "createdFrom", "2026-03-01");
        assertRows(PATH, List.of(1, 11), "createdTo", "2026-03-01");
        assertRows(PATH, List.of(12), "active", "false");
        assertRows(PATH, List.of(11), "role", "OPERADOR", "active", "true", "search", "BRUNO",
                "createdFrom", "2026-03-01", "createdTo", "2026-03-31");
        assertRows(PATH, List.of(), "role", "MECANICO", "active", "true");
    }

    @ParameterizedTest
    @CsvSource({
            "id, 1 11 12 13, 13 12 11 1",
            "name, 1 12 11 13, 13 11 12 1",
            "email, 1 12 11 13, 13 11 12 1",
            "role, 1 12 11 13, 13 11 12 1",
            "active, 12 1 11 13, 13 11 1 12",
            "createdAt, 1 11 12 13, 13 12 11 1"
    })
    @DisplayName("deve ordenar todas as colunas nos dois sentidos")
    void shouldSortUsers(String field, String ascending, String descending) throws Exception {
        assertSort(PATH, field, ascending, descending);
    }

    @Test
    @DisplayName("deve paginar por perfil com ordenacao")
    void shouldPaginateUsers() throws Exception {
        list(PATH, "role", "OPERADOR", "sort", "name,desc", "size", "1", "page", "1")
                .andExpect(jsonPath("$.totalElements").value(2))
                .andExpect(jsonPath("$.content[*].id", contains(11)));
    }
}
