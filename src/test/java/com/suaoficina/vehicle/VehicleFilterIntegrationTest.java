package com.suaoficina.vehicle;

import com.suaoficina.IntegrationTest;
import com.suaoficina.client.Client;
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
import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class VehicleFilterIntegrationTest extends IntegrationTest {

    private static final String SORT_ERROR = "Campo de ordenação inválido";
    private static final String INVALID_PARAMETER = "Não foi possível processar a requisição. Verifique os dados enviados.";

    @Autowired
    private JdbcTemplate jdbcTemplate;

    private Client ana;
    private Client bruno;

    @BeforeEach
    void setUp() {
        ana = clientRepository.save(Client.builder().name("Ana").build());
        bruno = clientRepository.save(Client.builder().name("Bruno").build());
        saveVehicle(ana, "AAA1111", "Honda", "CG 160", "2020", 1000, true, LocalDateTime.of(2026, 2, 28, 23, 59, 59));
        saveVehicle(ana, "BBB2222", "Yamaha", "Fazer 250", "2019", 3000, true, LocalDateTime.of(2026, 3, 1, 0, 0, 0));
        saveVehicle(bruno, "CCC3333", "Honda", "Biz 125", "2020", 2000, false, LocalDateTime.of(2026, 3, 31, 23, 59, 59));
        saveVehicle(bruno, "DDD4444", "Yamaha", "MT-03", null, null, true, LocalDateTime.of(2026, 4, 1, 0, 0, 0));
    }

    private ResultActions list(String... paramsAndValues) throws Exception {
        var request = authorized(get("/vehicles"));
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
                    .andExpect(jsonPath("$.content[0].licensePlate").value("BBB2222"))
                    .andExpect(jsonPath("$.content[1].licensePlate").value("CCC3333"));
        }

        @Test
        @DisplayName("deve filtrar só pela data inicial ou só pela final")
        void shouldFilterByOneEnd() throws Exception {
            list("createdFrom", "2026-03-31")
                    .andExpect(jsonPath("$.totalElements").value(2))
                    .andExpect(jsonPath("$.content[0].licensePlate").value("CCC3333"));
            list("createdTo", "2026-03-01")
                    .andExpect(jsonPath("$.totalElements").value(2))
                    .andExpect(jsonPath("$.content[1].licensePlate").value("BBB2222"));
        }

        @Test
        @DisplayName("deve devolver lista vazia para um período sem cadastros")
        void shouldReturnEmptyForPeriodWithoutVehicles() throws Exception {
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
    @DisplayName("marca, modelo, ano e proprietário")
    class VehicleAttributes {

        @Test
        @DisplayName("deve filtrar pela marca, ignorando a caixa e os espaços das pontas")
        void shouldFilterByBrand() throws Exception {
            list("brand", " hond ")
                    .andExpect(jsonPath("$.totalElements").value(2))
                    .andExpect(jsonPath("$.content[*].licensePlate", containsInAnyOrder("AAA1111", "CCC3333")));
        }

        @Test
        @DisplayName("deve filtrar pelo modelo, ignorando a caixa")
        void shouldFilterByModel() throws Exception {
            list("model", "fazer")
                    .andExpect(jsonPath("$.totalElements").value(1))
                    .andExpect(jsonPath("$.content[0].licensePlate").value("BBB2222"));
            list("model", "mt-03")
                    .andExpect(jsonPath("$.totalElements").value(1));
        }

        @Test
        @DisplayName("deve filtrar pelo ano exato")
        void shouldFilterByExactYear() throws Exception {
            list("year", "2020")
                    .andExpect(jsonPath("$.totalElements").value(2))
                    .andExpect(jsonPath("$.content[*].licensePlate", containsInAnyOrder("AAA1111", "CCC3333")));
            list("year", "202").andExpect(jsonPath("$.totalElements").value(0));
            list("year", "2021").andExpect(jsonPath("$.totalElements").value(0));
        }

        @Test
        @DisplayName("deve filtrar pelo proprietário")
        void shouldFilterByOwner() throws Exception {
            list("clientId", ana.getId().toString())
                    .andExpect(jsonPath("$.totalElements").value(2))
                    .andExpect(jsonPath("$.content[*].licensePlate", containsInAnyOrder("AAA1111", "BBB2222")));
            list("clientId", "999999")
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.totalElements").value(0));
        }

        @Test
        @DisplayName("deve tratar marca, modelo e ano em branco como sem filtro")
        void shouldIgnoreBlankFilters() throws Exception {
            list("brand", "  ", "model", "", "year", " ")
                    .andExpect(jsonPath("$.totalElements").value(4));
        }

        @Test
        @DisplayName("deve combinar marca, modelo, ano, proprietário, período, situação e busca")
        void shouldCombineEveryFilter() throws Exception {
            list("brand", "honda", "year", "2020", "clientId", bruno.getId().toString(),
                    "createdFrom", "2026-03-01", "createdTo", "2026-03-31", "active", "false",
                    "model", "biz", "search", "ccc")
                    .andExpect(jsonPath("$.totalElements").value(1))
                    .andExpect(jsonPath("$.content[0].licensePlate").value("CCC3333"));
            list("brand", "honda", "clientId", bruno.getId().toString(), "active", "true")
                    .andExpect(jsonPath("$.totalElements").value(0));
            list("brand", "honda", "year", "2019")
                    .andExpect(jsonPath("$.totalElements").value(0));
        }

        @Test
        @DisplayName("deve recusar proprietário que não é número")
        void shouldRejectNonNumericOwner() throws Exception {
            list("clientId", "abc")
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.message").value(INVALID_PARAMETER));
        }
    }

    @Nested
    @DisplayName("ordenação")
    class Sorting {

        @Test
        @DisplayName("deve manter a placa crescente por padrão")
        void shouldKeepPlateAscendingByDefault() throws Exception {
            list().andExpect(jsonPath("$.content[0].licensePlate").value("AAA1111"))
                    .andExpect(jsonPath("$.content[3].licensePlate").value("DDD4444"));
        }

        @Test
        @DisplayName("deve ordenar pela marca com desempate pelo id")
        void shouldSortByBrandWithTiebreaker() throws Exception {
            list("sort", "brand,asc")
                    .andExpect(jsonPath("$.content[0].licensePlate").value("AAA1111"))
                    .andExpect(jsonPath("$.content[1].licensePlate").value("CCC3333"))
                    .andExpect(jsonPath("$.content[2].licensePlate").value("BBB2222"));
            list("sort", "brand,desc")
                    .andExpect(jsonPath("$.content[0].licensePlate").value("DDD4444"))
                    .andExpect(jsonPath("$.content[1].licensePlate").value("BBB2222"))
                    .andExpect(jsonPath("$.content[2].licensePlate").value("CCC3333"));
        }

        @Test
        @DisplayName("deve ordenar pelo ano mantendo os veículos sem ano por último")
        void shouldSortByYearKeepingVehiclesWithoutYearLast() throws Exception {
            list("sort", "year,asc")
                    .andExpect(jsonPath("$.totalElements").value(4))
                    .andExpect(jsonPath("$.content[0].licensePlate").value("BBB2222"))
                    .andExpect(jsonPath("$.content[3].licensePlate").value("DDD4444"));
            list("sort", "year,desc")
                    .andExpect(jsonPath("$.totalElements").value(4))
                    .andExpect(jsonPath("$.content[0].licensePlate").value("CCC3333"))
                    .andExpect(jsonPath("$.content[3].licensePlate").value("DDD4444"));
        }

        @Test
        @DisplayName("deve ordenar pela quilometragem mantendo os veículos sem valor por último")
        void shouldSortByMileageKeepingVehiclesWithoutValueLast() throws Exception {
            list("sort", "currentMileage,desc")
                    .andExpect(jsonPath("$.totalElements").value(4))
                    .andExpect(jsonPath("$.content[0].licensePlate").value("BBB2222"))
                    .andExpect(jsonPath("$.content[3].licensePlate").value("DDD4444"));
        }

        @Test
        @DisplayName("deve ordenar pelo nome do proprietário e pelo cadastro")
        void shouldSortByOwnerNameAndCreatedAt() throws Exception {
            list("sort", "client.name,desc")
                    .andExpect(jsonPath("$.content[0].licensePlate").value("DDD4444"))
                    .andExpect(jsonPath("$.content[3].licensePlate").value("AAA1111"));
            list("sort", "createdAt,desc")
                    .andExpect(jsonPath("$.content[0].licensePlate").value("DDD4444"))
                    .andExpect(jsonPath("$.content[3].licensePlate").value("AAA1111"));
        }

        @Test
        @DisplayName("deve ordenar junto com os filtros e paginar")
        void shouldSortWithFiltersAndPaginate() throws Exception {
            list("brand", "a", "sort", "licensePlate,desc", "size", "2", "page", "1")
                    .andExpect(jsonPath("$.totalElements").value(4))
                    .andExpect(jsonPath("$.content.length()").value(2))
                    .andExpect(jsonPath("$.content[0].licensePlate").value("BBB2222"));
        }

        @ParameterizedTest
        @ValueSource(strings = { "nope", "client", "client.nope", "client.passwordHash", "serviceOrders",
                "chassisNumber", "notes", "length(brand)" })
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
                vehicleRepository.deleteAll();
                clientRepository.deleteAll();
                saveRow(1);
                long queriesForOneRow = countQueries(statistics);
                for (int i = 2; i <= 5; i++) {
                    saveRow(i);
                }

                assertThat(countQueries(statistics)).isEqualTo(queriesForOneRow);
            } finally {
                statistics.setStatisticsEnabled(false);
            }
        }

        private long countQueries(Statistics statistics) throws Exception {
            statistics.clear();
            list("brand", "hon", "model", "cg", "year", "2020", "createdFrom", "2000-01-01",
                    "createdTo", "2999-12-31", "sort", "client.name,desc")
                    .andExpect(status().isOk());
            return statistics.getPrepareStatementCount();
        }

        private void saveRow(int number) {
            Client owner = clientRepository.save(Client.builder().name("Dono " + number).build());
            saveVehicle(owner, "QRY000" + number, "Honda", "CG 160", "2020", 100, true,
                    LocalDateTime.of(2026, 3, number, 8, 0));
        }
    }

    @Nested
    @DisplayName("acesso por perfil")
    class RoleAccess {

        @ParameterizedTest
        @EnumSource(Role.class)
        @DisplayName("deve permitir todos os filtros e a ordenação a qualquer perfil logado")
        void shouldAllowEveryRole(Role role) throws Exception {
            User user = createUser("perfil-" + role.name().toLowerCase() + "@test.com", role);

            mockMvc.perform(get("/vehicles").header("Authorization", bearer(user))
                    .param("brand", "honda").param("model", "cg").param("year", "2020")
                    .param("clientId", ana.getId().toString())
                    .param("createdFrom", "2026-02-28").param("createdTo", "2026-02-28")
                    .param("sort", "client.name,asc"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.totalElements").value(1));
        }

        @Test
        @DisplayName("não deve listar sem estar logado")
        void shouldRequireAuthentication() throws Exception {
            mockMvc.perform(get("/vehicles").param("brand", "honda"))
                    .andExpect(status().is4xxClientError());
        }
    }

    private Vehicle saveVehicle(Client owner, String plate, String brand, String model, String year,
            Integer mileage, boolean active, LocalDateTime createdAt) {
        Vehicle vehicle = vehicleRepository.save(Vehicle.builder()
                .client(owner)
                .licensePlate(plate)
                .brand(brand)
                .model(model)
                .year(year)
                .currentMileage(mileage)
                .active(active)
                .build());
        Backdating.createdAt(jdbcTemplate, "vehicles", vehicle.getId(), createdAt);
        return vehicle;
    }
}
