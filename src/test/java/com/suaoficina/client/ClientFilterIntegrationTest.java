package com.suaoficina.client;

import com.suaoficina.IntegrationTest;
import com.suaoficina.shared.Backdating;
import com.suaoficina.user.Role;
import com.suaoficina.user.User;
import jakarta.persistence.EntityManagerFactory;
import org.hibernate.SessionFactory;
import org.hibernate.stat.Statistics;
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

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class ClientFilterIntegrationTest extends IntegrationTest {

    private static final String SORT_ERROR = "Campo de ordenação inválido";
    private static final String INVALID_PARAMETER = "Não foi possível processar a requisição. Verifique os dados enviados.";

    @Autowired
    private JdbcTemplate jdbcTemplate;

    private Client beforeStart;
    private Client atStart;
    private Client atEnd;
    private Client afterEnd;

    @BeforeEach
    void setUp() {
        beforeStart = saveClient("Carla", "São Paulo", LocalDateTime.of(2026, 2, 28, 23, 59, 59), true);
        atStart = saveClient("Bruno", "Campinas", LocalDateTime.of(2026, 3, 1, 0, 0, 0), true);
        atEnd = saveClient("Ana", "Santos", LocalDateTime.of(2026, 3, 31, 23, 59, 59), false);
        afterEnd = saveClient("Davi", null, LocalDateTime.of(2026, 4, 1, 0, 0, 0), true);
    }

    private ResultActions list(String... paramsAndValues) throws Exception {
        var request = authorized(get("/clients"));
        for (int i = 0; i < paramsAndValues.length; i += 2) {
            request.param(paramsAndValues[i], paramsAndValues[i + 1]);
        }
        return mockMvc.perform(request);
    }

    @Nested
    @DisplayName("período de cadastro")
    class RegistrationPeriod {

        @Test
        @DisplayName("deve incluir o primeiro e o último dia do período")
        void shouldIncludeBothBoundaryDays() throws Exception {
            list("createdFrom", "2026-03-01", "createdTo", "2026-03-31")
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.totalElements").value(2))
                    .andExpect(jsonPath("$.content[0].name").value("Ana"))
                    .andExpect(jsonPath("$.content[1].name").value("Bruno"));
        }

        @Test
        @DisplayName("deve filtrar só pela data inicial ou só pela final")
        void shouldFilterByOneEnd() throws Exception {
            list("createdFrom", "2026-03-31")
                    .andExpect(jsonPath("$.totalElements").value(2))
                    .andExpect(jsonPath("$.content[0].name").value("Ana"))
                    .andExpect(jsonPath("$.content[1].name").value("Davi"));
            list("createdTo", "2026-03-01")
                    .andExpect(jsonPath("$.totalElements").value(2))
                    .andExpect(jsonPath("$.content[0].name").value("Bruno"))
                    .andExpect(jsonPath("$.content[1].name").value("Carla"));
        }

        @Test
        @DisplayName("deve aceitar um período de um único dia")
        void shouldAcceptSingleDay() throws Exception {
            list("createdFrom", "2026-04-01", "createdTo", "2026-04-01")
                    .andExpect(jsonPath("$.totalElements").value(1))
                    .andExpect(jsonPath("$.content[0].name").value("Davi"));
        }

        @Test
        @DisplayName("deve combinar o período com busca e situação")
        void shouldCombineWithSearchAndActive() throws Exception {
            list("createdFrom", "2026-03-01", "createdTo", "2026-03-31", "active", "true")
                    .andExpect(jsonPath("$.totalElements").value(1))
                    .andExpect(jsonPath("$.content[0].name").value("Bruno"));
            list("createdFrom", "2026-03-01", "createdTo", "2026-03-31", "search", "ana")
                    .andExpect(jsonPath("$.totalElements").value(1))
                    .andExpect(jsonPath("$.content[0].name").value("Ana"));
            list("createdFrom", "2026-03-01", "createdTo", "2026-03-31", "search", "carla")
                    .andExpect(jsonPath("$.totalElements").value(0));
        }

        @Test
        @DisplayName("deve devolver lista vazia para um período sem cadastros")
        void shouldReturnEmptyForPeriodWithoutClients() throws Exception {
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
        @ValueSource(strings = { "01/03/2026", "2026-13-01", "2026-02-30", "abc", "2026-03-01T10:00:00" })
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
            list().andExpect(jsonPath("$.content[0].name").value("Ana"))
                    .andExpect(jsonPath("$.content[3].name").value("Davi"));
        }

        @Test
        @DisplayName("deve ordenar pelo cadastro nos dois sentidos")
        void shouldSortByCreatedAt() throws Exception {
            list("sort", "createdAt,desc")
                    .andExpect(jsonPath("$.content[0].name").value("Davi"))
                    .andExpect(jsonPath("$.content[3].name").value("Carla"));
            list("sort", "createdAt,asc")
                    .andExpect(jsonPath("$.content[0].name").value("Carla"));
        }

        @Test
        @DisplayName("deve ordenar pela cidade mantendo os clientes sem cidade por último")
        void shouldSortByCityKeepingClientsWithoutCityLast() throws Exception {
            list("sort", "city,asc")
                    .andExpect(jsonPath("$.totalElements").value(4))
                    .andExpect(jsonPath("$.content[0].name").value("Bruno"))
                    .andExpect(jsonPath("$.content[3].name").value("Davi"));
            list("sort", "city,desc")
                    .andExpect(jsonPath("$.totalElements").value(4))
                    .andExpect(jsonPath("$.content[0].name").value("Carla"))
                    .andExpect(jsonPath("$.content[3].name").value("Davi"));
        }

        @Test
        @DisplayName("deve ordenar junto com o período e paginar")
        void shouldSortWithPeriodAndPaginate() throws Exception {
            list("createdFrom", "2026-03-01", "sort", "name,desc", "size", "2", "page", "1")
                    .andExpect(jsonPath("$.totalElements").value(3))
                    .andExpect(jsonPath("$.content.length()").value(1))
                    .andExpect(jsonPath("$.content[0].name").value("Ana"));
        }

        @ParameterizedTest
        @ValueSource(strings = { "nope", "vehicles", "serviceOrders", "notes", "totalVehicles", "name.nope",
                "length(name)" })
        @DisplayName("deve recusar campo de ordenação fora da lista")
        void shouldRejectUnknownSortField(String property) throws Exception {
            list("sort", property)
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.message").value(SORT_ERROR));
        }
    }

    @Nested
    @DisplayName("consultas")
    class QueryCount {

        @Autowired
        private EntityManagerFactory entityManagerFactory;

        @Test
        @DisplayName("não deve crescer o número de consultas com o número de linhas ao filtrar e ordenar")
        void shouldNotIssueQueriesPerRowWhenFilteringAndSorting() throws Exception {
            Statistics statistics = entityManagerFactory.unwrap(SessionFactory.class).getStatistics();
            statistics.setStatisticsEnabled(true);
            try {
                clientRepository.deleteAll();
                saveClient("Um", "Cidade", LocalDateTime.of(2026, 3, 1, 8, 0), true);
                long queriesForOneRow = countQueries(statistics);
                for (int i = 2; i <= 5; i++) {
                    saveClient("Cliente " + i, "Cidade", LocalDateTime.of(2026, 3, i, 8, 0), true);
                }

                assertThat(countQueries(statistics)).isEqualTo(queriesForOneRow);
            } finally {
                statistics.setStatisticsEnabled(false);
            }
        }

        private long countQueries(Statistics statistics) throws Exception {
            statistics.clear();
            list("createdFrom", "2000-01-01", "createdTo", "2999-12-31", "sort", "city,desc")
                    .andExpect(status().isOk());
            return statistics.getPrepareStatementCount();
        }
    }

    @Nested
    @DisplayName("acesso por perfil")
    class RoleAccess {

        @ParameterizedTest
        @EnumSource(value = Role.class, names = { "ADMIN", "OPERADOR" })
        @DisplayName("deve permitir filtros a admin e operador")
        void shouldAllowStaff(Role role) throws Exception {
            User user = createUser("perfil-" + role.name().toLowerCase() + "@test.com", role);

            mockMvc.perform(get("/clients").header("Authorization", bearer(user))
                    .param("createdFrom", "2026-03-01").param("createdTo", "2026-03-31")
                    .param("sort", "name,desc"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.totalElements").value(2));
        }

        @Test
        @DisplayName("não deve listar sem estar logado")
        void shouldRequireAuthentication() throws Exception {
            mockMvc.perform(get("/clients").param("createdFrom", "2026-03-01"))
                    .andExpect(status().is4xxClientError());
        }
    }

    private Client saveClient(String name, String city, LocalDateTime createdAt, boolean active) {
        Client client = clientRepository.save(Client.builder().name(name).city(city).active(active).build());
        Backdating.createdAt(jdbcTemplate, "clients", client.getId(), createdAt);
        return client;
    }
}
