package com.suaoficina.user;

import com.suaoficina.IntegrationTest;
import com.suaoficina.shared.Backdating;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.ResultActions;

import java.time.LocalDateTime;

import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.hamcrest.Matchers.everyItem;
import static org.hamcrest.Matchers.is;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class UserFilterIntegrationTest extends IntegrationTest {

    private static final String SORT_ERROR = "Campo de ordenação inválido";
    private static final String INVALID_PARAMETER = "Não foi possível processar a requisição. Verifique os dados enviados.";

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @BeforeEach
    void setUp() {
        Backdating.createdAt(jdbcTemplate, "users", admin.getId(), LocalDateTime.of(2026, 1, 1, 8, 0));
        saveUser("carla@test.com", Role.OPERADOR, LocalDateTime.of(2026, 2, 28, 23, 59, 59), true);
        saveUser("bruno@test.com", Role.MECANICO, LocalDateTime.of(2026, 3, 1, 0, 0, 0), true);
        saveUser("ana@test.com", Role.MECANICO, LocalDateTime.of(2026, 3, 31, 23, 59, 59), false);
        saveUser("davi@test.com", Role.OPERADOR, LocalDateTime.of(2026, 4, 1, 0, 0, 0), true);
    }

    private ResultActions list(String... paramsAndValues) throws Exception {
        var request = authorized(get("/users"));
        for (int i = 0; i < paramsAndValues.length; i += 2) {
            request.param(paramsAndValues[i], paramsAndValues[i + 1]);
        }
        return mockMvc.perform(request);
    }

    @Nested
    @DisplayName("nível de acesso")
    class RoleFilter {

        @ParameterizedTest
        @EnumSource(Role.class)
        @DisplayName("deve filtrar pelo nível de acesso")
        void shouldFilterByRole(Role role) throws Exception {
            int expected = switch (role) {
                case ADMIN -> 1;
                case OPERADOR -> 2;
                case MECANICO -> 2;
            };

            list("role", role.name())
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.totalElements").value(expected))
                    .andExpect(jsonPath("$.content[*].role").value(everyItem(is(role.name()))));
        }

        @Test
        @DisplayName("deve combinar o nível de acesso com situação, busca e período")
        void shouldCombineWithOtherFilters() throws Exception {
            list("role", "MECANICO", "active", "true")
                    .andExpect(jsonPath("$.totalElements").value(1))
                    .andExpect(jsonPath("$.content[0].email").value("bruno@test.com"));
            list("role", "MECANICO", "search", "ana")
                    .andExpect(jsonPath("$.totalElements").value(1))
                    .andExpect(jsonPath("$.content[0].email").value("ana@test.com"));
            list("role", "OPERADOR", "createdFrom", "2026-03-01", "createdTo", "2026-03-31")
                    .andExpect(jsonPath("$.totalElements").value(0));
        }

        @Test
        @DisplayName("deve recusar nível de acesso desconhecido ou em minúsculas")
        void shouldRejectUnknownRole() throws Exception {
            list("role", "GERENTE").andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.message").value(INVALID_PARAMETER));
            list("role", "admin").andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.message").value(INVALID_PARAMETER));
        }
    }

    @Nested
    @DisplayName("período de cadastro")
    class RegistrationPeriod {

        @Test
        @DisplayName("deve incluir o primeiro e o último dia do período")
        void shouldIncludeBothBoundaryDays() throws Exception {
            list("createdFrom", "2026-03-01", "createdTo", "2026-03-31")
                    .andExpect(jsonPath("$.totalElements").value(2))
                    .andExpect(jsonPath("$.content[0].email").value("ana@test.com"))
                    .andExpect(jsonPath("$.content[1].email").value("bruno@test.com"));
        }

        @Test
        @DisplayName("deve filtrar só pela data inicial ou só pela final")
        void shouldFilterByOneEnd() throws Exception {
            list("createdFrom", "2026-03-31")
                    .andExpect(jsonPath("$.totalElements").value(2))
                    .andExpect(jsonPath("$.content[*].email", containsInAnyOrder("ana@test.com", "davi@test.com")));
            list("createdTo", "2026-03-01")
                    .andExpect(jsonPath("$.totalElements").value(3))
                    .andExpect(jsonPath("$.content[*].email",
                            containsInAnyOrder("admin@test.com", "bruno@test.com", "carla@test.com")));
        }

        @Test
        @DisplayName("deve aceitar um período de um único dia")
        void shouldAcceptSingleDay() throws Exception {
            list("createdFrom", "2026-04-01", "createdTo", "2026-04-01")
                    .andExpect(jsonPath("$.totalElements").value(1))
                    .andExpect(jsonPath("$.content[0].email").value("davi@test.com"));
        }

        @Test
        @DisplayName("deve devolver lista vazia para um período sem cadastros")
        void shouldReturnEmptyForPeriodWithoutUsers() throws Exception {
            list("createdFrom", "2025-01-01", "createdTo", "2025-01-31")
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.totalElements").value(0));
        }

        @Test
        @DisplayName("deve recusar a data inicial posterior à final")
        void shouldRejectFromAfterTo() throws Exception {
            list("createdFrom", "2026-03-02", "createdTo", "2026-03-01")
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.message").value("A data inicial de cadastro não pode ser posterior à data final"));
        }

        @ParameterizedTest
        @ValueSource(strings = { "01/03/2026", "2026-13-01", "2026-02-30", "abc" })
        @DisplayName("deve recusar data fora do formato yyyy-MM-dd")
        void shouldRejectMalformedDate(String value) throws Exception {
            list("createdFrom", value)
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.message").value(INVALID_PARAMETER));
            list("createdTo", value)
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.message").value(INVALID_PARAMETER));
        }
    }

    @Nested
    @DisplayName("ordenação")
    class Sorting {

        @Test
        @DisplayName("deve manter o nome crescente por padrão")
        void shouldKeepNameAscendingByDefault() throws Exception {
            list().andExpect(jsonPath("$.totalElements").value(5))
                    .andExpect(jsonPath("$.content[0].email").value("admin@test.com"))
                    .andExpect(jsonPath("$.content[4].email").value("davi@test.com"));
        }

        @Test
        @DisplayName("deve ordenar pelo nível de acesso com desempate pelo id")
        void shouldSortByRoleWithTiebreaker() throws Exception {
            list("sort", "role,asc")
                    .andExpect(jsonPath("$.content[0].role").value("ADMIN"))
                    .andExpect(jsonPath("$.content[1].email").value("bruno@test.com"))
                    .andExpect(jsonPath("$.content[2].email").value("ana@test.com"))
                    .andExpect(jsonPath("$.content[3].email").value("carla@test.com"));
            list("sort", "role,desc")
                    .andExpect(jsonPath("$.content[0].email").value("davi@test.com"))
                    .andExpect(jsonPath("$.content[1].email").value("carla@test.com"))
                    .andExpect(jsonPath("$.content[2].email").value("ana@test.com"))
                    .andExpect(jsonPath("$.content[3].email").value("bruno@test.com"));
        }

        @Test
        @DisplayName("deve ordenar pelo cadastro e pela situação")
        void shouldSortByCreatedAtAndActive() throws Exception {
            list("sort", "createdAt,desc")
                    .andExpect(jsonPath("$.content[0].email").value("davi@test.com"))
                    .andExpect(jsonPath("$.content[4].email").value("admin@test.com"));
            list("sort", "active,asc")
                    .andExpect(jsonPath("$.content[0].email").value("ana@test.com"));
        }

        @Test
        @DisplayName("deve ordenar junto com os filtros e paginar")
        void shouldSortWithFiltersAndPaginate() throws Exception {
            list("role", "OPERADOR", "sort", "email,desc", "size", "1", "page", "1")
                    .andExpect(jsonPath("$.totalElements").value(2))
                    .andExpect(jsonPath("$.content.length()").value(1))
                    .andExpect(jsonPath("$.content[0].email").value("carla@test.com"));
        }

        @ParameterizedTest
        @ValueSource(strings = { "nope", "passwordHash", "tokenVersion", "password", "authorities", "username",
                "length(name)" })
        @DisplayName("deve recusar campo de ordenação fora da lista, incluindo os dados de senha")
        void shouldRejectUnknownSortField(String property) throws Exception {
            list("sort", property)
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.message").value(SORT_ERROR));
        }
    }

    @Nested
    @DisplayName("acesso por perfil")
    class RoleAccess {

        @ParameterizedTest
        @EnumSource(value = Role.class, names = { "OPERADOR", "MECANICO" })
        @DisplayName("deve manter a lista restrita ao admin, também com os filtros novos")
        void shouldKeepListRestrictedToAdmin(Role role) throws Exception {
            User user = createUser("perfil-" + role.name().toLowerCase() + "@test.com", role);

            mockMvc.perform(get("/users").header("Authorization", bearer(user))
                    .param("role", "ADMIN").param("createdFrom", "2026-01-01").param("sort", "name,asc"))
                    .andExpect(status().isForbidden());
        }

        @Test
        @DisplayName("não deve listar sem estar logado")
        void shouldRequireAuthentication() throws Exception {
            mockMvc.perform(get("/users").param("role", "ADMIN"))
                    .andExpect(status().is4xxClientError());
        }

        @Test
        @DisplayName("deve manter a lista de mecânicos ativos aberta a qualquer perfil logado")
        void shouldKeepMechanicsListOpen() throws Exception {
            User operator = createUser("operador@test.com", Role.OPERADOR);

            mockMvc.perform(get("/users/mechanics").header("Authorization", bearer(operator)))
                    .andExpect(status().isOk());
        }
    }

    private void saveUser(String email, Role role, LocalDateTime createdAt, boolean active) {
        User user = createUser(email, role);
        user.setActive(active);
        userRepository.save(user);
        Backdating.createdAt(jdbcTemplate, "users", user.getId(), createdAt);
    }
}
