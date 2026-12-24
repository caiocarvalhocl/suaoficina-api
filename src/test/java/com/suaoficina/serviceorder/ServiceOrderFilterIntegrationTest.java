package com.suaoficina.serviceorder;

import com.suaoficina.IntegrationTest;
import com.suaoficina.client.Client;
import com.suaoficina.product.Product;
import com.suaoficina.shared.Backdating;
import com.suaoficina.user.Role;
import com.suaoficina.user.User;
import com.suaoficina.vehicle.Vehicle;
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
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.ResultActions;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class ServiceOrderFilterIntegrationTest extends IntegrationTest {

    private static final String SORT_ERROR = "Campo de ordenação inválido";
    private static final String INVALID_PARAMETER = "Não foi possível processar a requisição. Verifique os dados enviados.";

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private ServiceOrderItemRepository serviceOrderItemRepository;

    private Client maria;
    private Client joao;
    private Vehicle mariaVehicle;
    private Vehicle joaoVehicle;
    private Product oil;
    private Product filter;

    @BeforeEach
    void setUp() {
        maria = clientRepository.save(Client.builder().name("Maria").build());
        joao = clientRepository.save(Client.builder().name("João").build());
        mariaVehicle = saveVehicle(maria, "AAA1111", "CG 160");
        joaoVehicle = saveVehicle(joao, "BBB2222", "Fazer 250");
        oil = saveProduct("Óleo");
        filter = saveProduct("Filtro");
    }

    private ResultActions list(String... paramsAndValues) throws Exception {
        var request = authorized(get("/service-orders"));
        for (int i = 0; i < paramsAndValues.length; i += 2) {
            request.param(paramsAndValues[i], paramsAndValues[i + 1]);
        }
        return mockMvc.perform(request);
    }

    @Nested
    @DisplayName("período de abertura")
    class CreatedPeriod {

        private Long beforeStart;
        private Long atStart;
        private Long atEnd;
        private Long afterEnd;

        @BeforeEach
        void saveOrders() {
            beforeStart = saveOrder(maria, mariaVehicle, ServiceOrderStatus.OPEN,
                    LocalDateTime.of(2026, 2, 28, 23, 59, 59), null);
            atStart = saveOrder(maria, mariaVehicle, ServiceOrderStatus.OPEN,
                    LocalDateTime.of(2026, 3, 1, 0, 0, 0), null);
            atEnd = saveOrder(maria, mariaVehicle, ServiceOrderStatus.OPEN,
                    LocalDateTime.of(2026, 3, 31, 23, 59, 59), null);
            afterEnd = saveOrder(maria, mariaVehicle, ServiceOrderStatus.OPEN,
                    LocalDateTime.of(2026, 4, 1, 0, 0, 0), null);
        }

        @Test
        @DisplayName("deve incluir o primeiro e o último dia do período")
        void shouldIncludeBothBoundaryDays() throws Exception {
            list("createdFrom", "2026-03-01", "createdTo", "2026-03-31")
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.totalElements").value(2))
                    .andExpect(jsonPath("$.content[0].id").value(atEnd))
                    .andExpect(jsonPath("$.content[1].id").value(atStart));
        }

        @Test
        @DisplayName("deve filtrar só pela data inicial")
        void shouldFilterOnlyByFrom() throws Exception {
            list("createdFrom", "2026-03-31")
                    .andExpect(jsonPath("$.totalElements").value(2))
                    .andExpect(jsonPath("$.content[0].id").value(afterEnd))
                    .andExpect(jsonPath("$.content[1].id").value(atEnd));
        }

        @Test
        @DisplayName("deve filtrar só pela data final")
        void shouldFilterOnlyByTo() throws Exception {
            list("createdTo", "2026-03-01")
                    .andExpect(jsonPath("$.totalElements").value(2))
                    .andExpect(jsonPath("$.content[0].id").value(atStart))
                    .andExpect(jsonPath("$.content[1].id").value(beforeStart));
        }

        @Test
        @DisplayName("deve aceitar um período de um único dia")
        void shouldAcceptSingleDay() throws Exception {
            list("createdFrom", "2026-03-31", "createdTo", "2026-03-31")
                    .andExpect(jsonPath("$.totalElements").value(1))
                    .andExpect(jsonPath("$.content[0].id").value(atEnd));
        }

        @Test
        @DisplayName("deve devolver lista vazia para um período sem ordens")
        void shouldReturnEmptyForPeriodWithoutOrders() throws Exception {
            list("createdFrom", "2025-01-01", "createdTo", "2025-01-31")
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.totalElements").value(0));
        }

        @Test
        @DisplayName("deve recusar a data inicial posterior à final")
        void shouldRejectFromAfterTo() throws Exception {
            list("createdFrom", "2026-03-02", "createdTo", "2026-03-01")
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.message").value("A data inicial de abertura não pode ser posterior à data final"));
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
    @DisplayName("período de conclusão")
    class CompletedPeriod {

        private Long completedAtStart;
        private Long completedAtEnd;
        private Long completedAfter;
        private Long notCompleted;

        @BeforeEach
        void saveOrders() {
            completedAtStart = saveOrder(maria, mariaVehicle, ServiceOrderStatus.COMPLETED,
                    LocalDateTime.of(2026, 1, 5, 9, 0), LocalDateTime.of(2026, 3, 1, 0, 0, 0));
            completedAtEnd = saveOrder(maria, mariaVehicle, ServiceOrderStatus.COMPLETED,
                    LocalDateTime.of(2026, 1, 6, 9, 0), LocalDateTime.of(2026, 3, 31, 23, 59, 59));
            completedAfter = saveOrder(maria, mariaVehicle, ServiceOrderStatus.COMPLETED,
                    LocalDateTime.of(2026, 1, 7, 9, 0), LocalDateTime.of(2026, 4, 1, 0, 0, 0));
            notCompleted = saveOrder(maria, mariaVehicle, ServiceOrderStatus.IN_PROGRESS,
                    LocalDateTime.of(2026, 3, 15, 9, 0), null);
        }

        @Test
        @DisplayName("deve incluir o primeiro e o último dia e ignorar as ordens não concluídas")
        void shouldIncludeBoundaryDaysAndSkipUncompleted() throws Exception {
            list("completedFrom", "2026-03-01", "completedTo", "2026-03-31")
                    .andExpect(jsonPath("$.totalElements").value(2))
                    .andExpect(jsonPath("$.content[0].id").value(completedAtEnd))
                    .andExpect(jsonPath("$.content[1].id").value(completedAtStart));
        }

        @Test
        @DisplayName("deve filtrar só pela data inicial ou só pela final")
        void shouldFilterByOneEnd() throws Exception {
            list("completedFrom", "2026-04-01")
                    .andExpect(jsonPath("$.totalElements").value(1))
                    .andExpect(jsonPath("$.content[0].id").value(completedAfter));
            list("completedTo", "2026-03-01")
                    .andExpect(jsonPath("$.totalElements").value(1))
                    .andExpect(jsonPath("$.content[0].id").value(completedAtStart));
        }

        @Test
        @DisplayName("deve combinar o período de abertura com o de conclusão")
        void shouldCombineWithCreatedPeriod() throws Exception {
            list("createdFrom", "2026-01-06", "createdTo", "2026-01-07",
                    "completedFrom", "2026-03-01", "completedTo", "2026-03-31")
                    .andExpect(jsonPath("$.totalElements").value(1))
                    .andExpect(jsonPath("$.content[0].id").value(completedAtEnd));
        }

        @Test
        @DisplayName("deve recusar a data inicial posterior à final")
        void shouldRejectFromAfterTo() throws Exception {
            list("completedFrom", "2026-03-02", "completedTo", "2026-03-01")
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.message").value("A data inicial de conclusão não pode ser posterior à data final"));
        }

        @Test
        @DisplayName("deve recusar data fora do formato yyyy-MM-dd")
        void shouldRejectMalformedDate() throws Exception {
            list("completedTo", "31/03/2026")
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.message").value(INVALID_PARAMETER));
        }

        @Test
        @DisplayName("deve usar a data de conclusão registrada ao concluir pela API")
        void shouldUseCompletionDateRecordedByTheApi() throws Exception {
            Long orderId = saveOrder(maria, mariaVehicle, ServiceOrderStatus.IN_PROGRESS, null, null);
            addPartItem(orderId, oil, 1);
            mockMvc.perform(authorized(patch("/service-orders/" + orderId + "/status"))
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("{\"status\":\"COMPLETED\"}"))
                    .andExpect(status().isOk());

            String today = LocalDate.now().toString();
            list("completedFrom", today, "completedTo", today, "clientId", maria.getId().toString())
                    .andExpect(jsonPath("$.totalElements").value(1))
                    .andExpect(jsonPath("$.content[0].id").value(orderId));
        }
    }

    @Nested
    @DisplayName("cliente, veículo e produto")
    class ClientVehicleProduct {

        private Long mariaOrder;
        private Long joaoOrder;
        private Long joaoQuote;

        @BeforeEach
        void saveOrders() {
            mariaOrder = saveOrder(maria, mariaVehicle, ServiceOrderStatus.OPEN, null, null);
            joaoOrder = saveOrder(joao, joaoVehicle, ServiceOrderStatus.IN_PROGRESS, null, null);
            joaoQuote = saveOrder(joao, joaoVehicle, ServiceOrderStatus.QUOTE, null, null);
            addPartItem(mariaOrder, oil, 1);
            addPartItem(joaoOrder, oil, 2);
            addPartItem(joaoOrder, oil, 3);
            addPartItem(joaoOrder, filter, 1);
            addPartItem(joaoQuote, filter, 1);
        }

        @Test
        @DisplayName("deve filtrar pelo cliente")
        void shouldFilterByClient() throws Exception {
            list("clientId", maria.getId().toString())
                    .andExpect(jsonPath("$.totalElements").value(1))
                    .andExpect(jsonPath("$.content[0].id").value(mariaOrder));
            list("clientId", joao.getId().toString())
                    .andExpect(jsonPath("$.totalElements").value(2));
        }

        @Test
        @DisplayName("deve filtrar pelo veículo")
        void shouldFilterByVehicle() throws Exception {
            list("vehicleId", mariaVehicle.getId().toString())
                    .andExpect(jsonPath("$.totalElements").value(1))
                    .andExpect(jsonPath("$.content[0].id").value(mariaOrder));
            list("vehicleId", joaoVehicle.getId().toString())
                    .andExpect(jsonPath("$.totalElements").value(2));
        }

        @Test
        @DisplayName("deve filtrar pelo produto usado nos itens, sem repetir a OS com vários itens do produto")
        void shouldFilterByProductWithoutDuplicates() throws Exception {
            list("productId", oil.getId().toString())
                    .andExpect(jsonPath("$.totalElements").value(2))
                    .andExpect(jsonPath("$.content.length()").value(2));
            list("productId", filter.getId().toString())
                    .andExpect(jsonPath("$.totalElements").value(2));
        }

        @Test
        @DisplayName("deve ignorar itens de serviço ao filtrar por produto")
        void shouldIgnoreServiceItemsWhenFilteringByProduct() throws Exception {
            Long serviceOnly = saveOrder(maria, mariaVehicle, ServiceOrderStatus.OPEN, null, null);
            serviceOrderItemRepository.save(ServiceOrderItem.builder()
                    .serviceOrder(serviceOrderRepository.getReferenceById(serviceOnly))
                    .type(ServiceOrderItemType.SERVICE)
                    .description("Mão de obra")
                    .unitPrice(BigDecimal.TEN)
                    .build());

            list("productId", oil.getId().toString())
                    .andExpect(jsonPath("$.totalElements").value(2));
        }

        @Test
        @DisplayName("deve devolver lista vazia para cliente, veículo ou produto sem ordens")
        void shouldReturnEmptyForUnknownIds() throws Exception {
            list("clientId", "999999").andExpect(status().isOk()).andExpect(jsonPath("$.totalElements").value(0));
            list("vehicleId", "999999").andExpect(status().isOk()).andExpect(jsonPath("$.totalElements").value(0));
            list("productId", "999999").andExpect(status().isOk()).andExpect(jsonPath("$.totalElements").value(0));
        }

        @Test
        @DisplayName("deve combinar cliente, veículo e produto, que se restringem")
        void shouldCombineClientVehicleAndProduct() throws Exception {
            list("clientId", joao.getId().toString(), "vehicleId", joaoVehicle.getId().toString(),
                    "productId", filter.getId().toString())
                    .andExpect(jsonPath("$.totalElements").value(2));
            list("clientId", maria.getId().toString(), "productId", filter.getId().toString())
                    .andExpect(jsonPath("$.totalElements").value(0));
            list("clientId", maria.getId().toString(), "vehicleId", joaoVehicle.getId().toString())
                    .andExpect(jsonPath("$.totalElements").value(0));
        }

        @Test
        @DisplayName("deve combinar com status, busca e responsável")
        void shouldCombineWithExistingFilters() throws Exception {
            User mechanic = createUser("mecanico@test.com", Role.MECANICO);
            ServiceOrder order = serviceOrderRepository.findById(joaoOrder).orElseThrow();
            order.setResponsible(mechanic);
            serviceOrderRepository.save(order);

            list("productId", oil.getId().toString(), "status", "IN_PROGRESS", "search", "joão",
                    "responsibleId", mechanic.getId().toString(), "clientId", joao.getId().toString())
                    .andExpect(jsonPath("$.totalElements").value(1))
                    .andExpect(jsonPath("$.content[0].id").value(joaoOrder));
            list("productId", oil.getId().toString(), "status", "QUOTE")
                    .andExpect(jsonPath("$.totalElements").value(0));
            list("productId", filter.getId().toString(), "status", "QUOTE")
                    .andExpect(jsonPath("$.totalElements").value(1))
                    .andExpect(jsonPath("$.content[0].id").value(joaoQuote));
        }

        @ParameterizedTest
        @ValueSource(strings = { "clientId", "vehicleId", "productId" })
        @DisplayName("deve recusar identificador que não é número")
        void shouldRejectNonNumericId(String param) throws Exception {
            list(param, "abc")
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.message").value(INVALID_PARAMETER));
        }
    }

    @Nested
    @DisplayName("combinação com período")
    class CombinedWithPeriods {

        @Test
        @DisplayName("deve combinar período, cliente, produto, status e pagamento")
        void shouldCombineEverything() throws Exception {
            Long match = saveOrder(maria, mariaVehicle, ServiceOrderStatus.COMPLETED,
                    LocalDateTime.of(2026, 3, 10, 10, 0), LocalDateTime.of(2026, 3, 12, 10, 0));
            addPartItem(match, oil, 1);
            Long otherPeriod = saveOrder(maria, mariaVehicle, ServiceOrderStatus.COMPLETED,
                    LocalDateTime.of(2026, 5, 10, 10, 0), LocalDateTime.of(2026, 5, 12, 10, 0));
            addPartItem(otherPeriod, oil, 1);
            Long otherClient = saveOrder(joao, joaoVehicle, ServiceOrderStatus.COMPLETED,
                    LocalDateTime.of(2026, 3, 10, 10, 0), LocalDateTime.of(2026, 3, 12, 10, 0));
            addPartItem(otherClient, oil, 1);

            list("createdFrom", "2026-03-01", "createdTo", "2026-03-31",
                    "completedFrom", "2026-03-01", "completedTo", "2026-03-31",
                    "clientId", maria.getId().toString(), "productId", oil.getId().toString(),
                    "status", "COMPLETED", "paymentStatus", "UNPAID")
                    .andExpect(jsonPath("$.totalElements").value(0));
            list("createdFrom", "2026-03-01", "createdTo", "2026-03-31",
                    "completedFrom", "2026-03-01", "completedTo", "2026-03-31",
                    "clientId", maria.getId().toString(), "productId", oil.getId().toString(),
                    "status", "COMPLETED")
                    .andExpect(jsonPath("$.totalElements").value(1))
                    .andExpect(jsonPath("$.content[0].id").value(match));
        }
    }

    @Nested
    @DisplayName("ordenação")
    class Sorting {

        private Long first;
        private Long second;
        private Long third;

        @BeforeEach
        void saveOrders() {
            first = saveOrder(maria, mariaVehicle, ServiceOrderStatus.OPEN, LocalDateTime.of(2026, 3, 1, 8, 0), null);
            second = saveOrder(joao, joaoVehicle, ServiceOrderStatus.COMPLETED,
                    LocalDateTime.of(2026, 3, 2, 8, 0), LocalDateTime.of(2026, 3, 5, 8, 0));
            third = saveOrder(maria, mariaVehicle, ServiceOrderStatus.QUOTE, LocalDateTime.of(2026, 3, 3, 8, 0), null);
            setTotal(first, "30.00");
            setTotal(second, "10.00");
            setTotal(third, "20.00");
        }

        @Test
        @DisplayName("deve manter a abertura mais recente primeiro por padrão")
        void shouldKeepNewestFirstByDefault() throws Exception {
            list().andExpect(jsonPath("$.content[0].id").value(third))
                    .andExpect(jsonPath("$.content[2].id").value(first));
        }

        @Test
        @DisplayName("deve ordenar por valor total nos dois sentidos")
        void shouldSortByTotalAmount() throws Exception {
            list("sort", "totalAmount,asc")
                    .andExpect(jsonPath("$.content[0].id").value(second))
                    .andExpect(jsonPath("$.content[2].id").value(first));
            list("sort", "totalAmount,desc")
                    .andExpect(jsonPath("$.content[0].id").value(first))
                    .andExpect(jsonPath("$.content[2].id").value(second));
        }

        @Test
        @DisplayName("deve ordenar por cliente com desempate pelo id")
        void shouldSortByClientNameWithTiebreaker() throws Exception {
            list("sort", "client.name,asc")
                    .andExpect(jsonPath("$.content[0].id").value(second))
                    .andExpect(jsonPath("$.content[1].id").value(first))
                    .andExpect(jsonPath("$.content[2].id").value(third));
        }

        @Test
        @DisplayName("deve ordenar por placa, status e abertura")
        void shouldSortByPlateStatusAndCreation() throws Exception {
            list("sort", "vehicle.licensePlate,asc")
                    .andExpect(jsonPath("$.content[0].vehiclePlate").value("AAA1111"))
                    .andExpect(jsonPath("$.content[2].vehiclePlate").value("BBB2222"));
            list("sort", "status,desc")
                    .andExpect(jsonPath("$.content[0].status").value("QUOTE"));
            list("sort", "createdAt,asc")
                    .andExpect(jsonPath("$.content[0].id").value(first));
        }

        @Test
        @DisplayName("deve deixar as ordens sem data de conclusão por último nos dois sentidos")
        void shouldPutOrdersWithoutCompletionLast() throws Exception {
            list("sort", "completedAt,asc")
                    .andExpect(jsonPath("$.totalElements").value(3))
                    .andExpect(jsonPath("$.content[0].id").value(second));
            list("sort", "completedAt,desc")
                    .andExpect(jsonPath("$.totalElements").value(3))
                    .andExpect(jsonPath("$.content[0].id").value(second));
        }

        @Test
        @DisplayName("deve manter as ordens sem responsável ao ordenar por responsável")
        void shouldKeepOrdersWithoutResponsibleWhenSortingByResponsible() throws Exception {
            User mechanic = createUser("mecanico@test.com", Role.MECANICO);
            ServiceOrder order = serviceOrderRepository.findById(second).orElseThrow();
            order.setResponsible(mechanic);
            serviceOrderRepository.save(order);

            list("sort", "responsible.name,asc")
                    .andExpect(jsonPath("$.totalElements").value(3))
                    .andExpect(jsonPath("$.content[0].id").value(second));
            list("sort", "responsible.name,desc")
                    .andExpect(jsonPath("$.totalElements").value(3))
                    .andExpect(jsonPath("$.content[0].id").value(second));
        }

        @Test
        @DisplayName("deve ordenar junto com os filtros e paginar de forma estável")
        void shouldSortWithFiltersAndPaginate() throws Exception {
            list("clientId", maria.getId().toString(), "sort", "totalAmount,asc", "size", "1", "page", "1")
                    .andExpect(jsonPath("$.totalElements").value(2))
                    .andExpect(jsonPath("$.content.length()").value(1))
                    .andExpect(jsonPath("$.content[0].id").value(first));
        }

        @Test
        @DisplayName("deve ordenar também a consulta por veículo")
        void shouldSortByVehicleEndpoint() throws Exception {
            mockMvc.perform(authorized(get("/service-orders/vehicle/" + mariaVehicle.getId()))
                    .param("sort", "totalAmount,asc"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.content[0].id").value(third))
                    .andExpect(jsonPath("$.content[1].id").value(first));
        }

        @ParameterizedTest
        @ValueSource(strings = { "nope", "notes", "user.passwordHash", "items", "client", "client.nope",
                "length(totalAmount)", "approvedBy.passwordHash" })
        @DisplayName("deve recusar campo de ordenação fora da lista")
        void shouldRejectUnknownSortField(String property) throws Exception {
            list("sort", property + ",asc")
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.message").value(SORT_ERROR));
            mockMvc.perform(authorized(get("/service-orders/vehicle/" + mariaVehicle.getId()))
                    .param("sort", property))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.message").value(SORT_ERROR));
        }

        @Test
        @DisplayName("deve recusar o campo inválido mesmo havendo um campo válido antes dele")
        void shouldRejectInvalidFieldAmongValidOnes() throws Exception {
            mockMvc.perform(authorized(get("/service-orders")).param("sort", "totalAmount,asc")
                    .param("sort", "nope,desc"))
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
                saveRowWithResponsible(1);
                long queriesForOneRow = countQueries(statistics);
                for (int i = 2; i <= 5; i++) {
                    saveRowWithResponsible(i);
                }

                assertThat(countQueries(statistics)).isEqualTo(queriesForOneRow);
            } finally {
                statistics.setStatisticsEnabled(false);
            }
        }

        private long countQueries(Statistics statistics) throws Exception {
            statistics.clear();
            list("createdFrom", "2000-01-01", "createdTo", "2999-12-31", "completedTo", "2999-12-31",
                    "productId", oil.getId().toString(), "sort", "responsible.name,desc")
                    .andExpect(status().isOk());
            return statistics.getPrepareStatementCount();
        }

        private void saveRowWithResponsible(int number) {
            Long orderId = saveOrder(maria, mariaVehicle, ServiceOrderStatus.COMPLETED,
                    LocalDateTime.of(2026, 3, number, 8, 0), LocalDateTime.of(2026, 3, number, 9, 0));
            addPartItem(orderId, oil, 1);
            ServiceOrder order = serviceOrderRepository.findById(orderId).orElseThrow();
            order.setResponsible(createUser("responsavel" + number + "@test.com", Role.MECANICO));
            serviceOrderRepository.save(order);
        }
    }

    @Nested
    @DisplayName("acesso por perfil")
    class RoleAccess {

        @ParameterizedTest
        @EnumSource(Role.class)
        @DisplayName("deve permitir todos os filtros e a ordenação a qualquer perfil logado")
        void shouldAllowEveryRole(Role role) throws Exception {
            Long order = saveOrder(maria, mariaVehicle, ServiceOrderStatus.OPEN,
                    LocalDateTime.of(2026, 3, 10, 8, 0), null);
            addPartItem(order, oil, 1);
            User user = createUser("perfil-" + role.name().toLowerCase() + "@test.com", role);

            mockMvc.perform(get("/service-orders").header("Authorization", bearer(user))
                    .param("createdFrom", "2026-03-10").param("createdTo", "2026-03-10")
                    .param("clientId", maria.getId().toString())
                    .param("vehicleId", mariaVehicle.getId().toString())
                    .param("productId", oil.getId().toString())
                    .param("sort", "client.name,asc"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.totalElements").value(1));
        }

        @Test
        @DisplayName("não deve listar sem estar logado")
        void shouldRequireAuthentication() throws Exception {
            mockMvc.perform(get("/service-orders").param("clientId", maria.getId().toString()))
                    .andExpect(status().is4xxClientError());
        }

        @Test
        @DisplayName("não deve mostrar o custo ao mecânico ao filtrar por produto")
        void shouldKeepCostHiddenFromMechanic() throws Exception {
            Long order = saveOrder(maria, mariaVehicle, ServiceOrderStatus.OPEN, null, null);
            addPartItem(order, oil, 1);
            User mechanic = createUser("mecanico@test.com", Role.MECANICO);

            mockMvc.perform(get("/service-orders").header("Authorization", bearer(mechanic))
                    .param("productId", oil.getId().toString()))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.content[0].costAmount").doesNotExist());
        }
    }

    private Vehicle saveVehicle(Client owner, String plate, String model) {
        return vehicleRepository.save(Vehicle.builder()
                .client(owner)
                .licensePlate(plate)
                .brand("Honda")
                .model(model)
                .build());
    }

    private Product saveProduct(String name) {
        return productRepository.save(Product.builder()
                .name(name)
                .salePrice(BigDecimal.TEN)
                .stockQuantity(100)
                .build());
    }

    private Long saveOrder(Client owner, Vehicle vehicle, ServiceOrderStatus status, LocalDateTime createdAt,
            LocalDateTime completedAt) {
        Long id = serviceOrderRepository.save(ServiceOrder.builder()
                .client(owner)
                .vehicle(vehicle)
                .user(admin)
                .status(status)
                .completedAt(completedAt)
                .build()).getId();
        if (createdAt != null) {
            Backdating.createdAt(jdbcTemplate, "service_orders", id, createdAt);
        }
        return id;
    }

    private void addPartItem(Long orderId, Product product, int quantity) {
        serviceOrderItemRepository.save(ServiceOrderItem.builder()
                .serviceOrder(serviceOrderRepository.getReferenceById(orderId))
                .type(ServiceOrderItemType.PART)
                .product(product)
                .description(product.getName())
                .quantity(quantity)
                .unitPrice(BigDecimal.TEN)
                .build());
    }

    private void setTotal(Long orderId, String total) {
        ServiceOrder order = serviceOrderRepository.findById(orderId).orElseThrow();
        order.setTotalAmount(new BigDecimal(total));
        serviceOrderRepository.save(order);
    }
}
