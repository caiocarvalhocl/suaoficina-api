package com.suaoficina.product;

import com.suaoficina.IntegrationTest;
import com.suaoficina.category.Category;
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
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class ProductFilterIntegrationTest extends IntegrationTest {

    private static final String SORT_ERROR = "Campo de ordenação inválido";
    private static final String INVALID_PARAMETER = "Não foi possível processar a requisição. Verifique os dados enviados.";

    private Category oils;
    private Category filters;
    private Product oil;
    private Product filterAtMinimum;
    private Product spark;
    private Product pad;
    private Product inactiveBelt;

    @BeforeEach
    void setUp() {
        oils = categoryRepository.save(Category.builder().name("Óleos").build());
        filters = categoryRepository.save(Category.builder().name("Filtros").build());
        oil = saveProduct("Óleo 10W40", oils, "45.00", 50, 10, true);
        filterAtMinimum = saveProduct("Filtro de ar", filters, "30.00", 10, 10, true);
        spark = saveProduct("Vela", filters, "20.00", 0, 5, true);
        pad = saveProduct("Pastilha", null, "60.00", 0, 0, true);
        inactiveBelt = saveProduct("Correia", oils, "80.00", 1, 10, false);
    }

    private ResultActions list(String... paramsAndValues) throws Exception {
        var request = authorized(get("/products"));
        for (int i = 0; i < paramsAndValues.length; i += 2) {
            request.param(paramsAndValues[i], paramsAndValues[i + 1]);
        }
        return mockMvc.perform(request);
    }

    @Nested
    @DisplayName("categoria")
    class CategoryFilter {

        @Test
        @DisplayName("deve filtrar pela categoria")
        void shouldFilterByCategory() throws Exception {
            list("categoryId", filters.getId().toString())
                    .andExpect(jsonPath("$.totalElements").value(2))
                    .andExpect(jsonPath("$.content[*].name", containsInAnyOrder("Filtro de ar", "Vela")));
        }

        @Test
        @DisplayName("deve incluir os inativos da categoria e combinar com o filtro de ativo")
        void shouldCombineWithActive() throws Exception {
            list("categoryId", oils.getId().toString()).andExpect(jsonPath("$.totalElements").value(2));
            list("categoryId", oils.getId().toString(), "active", "false")
                    .andExpect(jsonPath("$.totalElements").value(1))
                    .andExpect(jsonPath("$.content[0].name").value("Correia"));
        }

        @Test
        @DisplayName("deve devolver lista vazia para categoria desconhecida")
        void shouldReturnEmptyForUnknownCategory() throws Exception {
            list("categoryId", "999999").andExpect(status().isOk()).andExpect(jsonPath("$.totalElements").value(0));
        }

        @Test
        @DisplayName("deve recusar categoria que não é número")
        void shouldRejectNonNumericCategory() throws Exception {
            list("categoryId", "abc")
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.message").value(INVALID_PARAMETER));
        }
    }

    @Nested
    @DisplayName("situação do estoque")
    class StockSituationFilter {

        @Test
        @DisplayName("LOW deve seguir a regra de estoque baixo: ativo e estoque até o mínimo")
        void shouldFollowLowStockRule() throws Exception {
            list("stockSituation", "LOW")
                    .andExpect(jsonPath("$.totalElements").value(3))
                    .andExpect(jsonPath("$.content[*].name", containsInAnyOrder("Filtro de ar", "Vela", "Pastilha")));
            mockMvc.perform(authorized(get("/products/low-stock")))
                    .andExpect(jsonPath("$.length()").value(3));
        }

        @Test
        @DisplayName("ZERO deve listar os produtos sem estoque")
        void shouldListZeroStock() throws Exception {
            list("stockSituation", "ZERO")
                    .andExpect(jsonPath("$.totalElements").value(2))
                    .andExpect(jsonPath("$.content[*].name", containsInAnyOrder("Vela", "Pastilha")));
        }

        @Test
        @DisplayName("NORMAL deve listar o estoque acima do mínimo")
        void shouldListNormalStock() throws Exception {
            list("stockSituation", "NORMAL")
                    .andExpect(jsonPath("$.totalElements").value(1))
                    .andExpect(jsonPath("$.content[0].name").value("Óleo 10W40"));
        }

        @Test
        @DisplayName("LOW não deve incluir o produto inativo, mesmo com estoque abaixo do mínimo")
        void shouldNotIncludeInactiveInLow() throws Exception {
            list("stockSituation", "LOW", "active", "false")
                    .andExpect(jsonPath("$.totalElements").value(0));
        }

        @Test
        @DisplayName("deve combinar a situação do estoque com categoria e busca")
        void shouldCombineWithCategoryAndSearch() throws Exception {
            list("stockSituation", "LOW", "categoryId", filters.getId().toString(), "search", "vel")
                    .andExpect(jsonPath("$.totalElements").value(1))
                    .andExpect(jsonPath("$.content[0].name").value("Vela"));
        }

        @Test
        @DisplayName("deve recusar situação desconhecida")
        void shouldRejectUnknownSituation() throws Exception {
            list("stockSituation", "HIGH")
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.message").value(INVALID_PARAMETER));
        }
    }

    @Nested
    @DisplayName("movimentação de estoque")
    class MovementFilter {

        @BeforeEach
        void saveMovements() {
            movement(oil, MovementType.IN, LocalDateTime.of(2026, 2, 28, 23, 59, 59));
            movement(oil, MovementType.OUT, LocalDateTime.of(2026, 3, 1, 0, 0, 0));
            movement(oil, MovementType.OUT, LocalDateTime.of(2026, 3, 15, 10, 0, 0));
            movement(filterAtMinimum, MovementType.IN, LocalDateTime.of(2026, 3, 31, 23, 59, 59));
            movement(spark, MovementType.ADJUSTMENT, LocalDateTime.of(2026, 4, 1, 0, 0, 0));
            movement(pad, MovementType.OUT, LocalDateTime.of(2026, 4, 10, 8, 0, 0));
        }

        @Test
        @DisplayName("deve filtrar pelo tipo, sem repetir o produto com vários movimentos")
        void shouldFilterByTypeWithoutDuplicates() throws Exception {
            list("movementType", "OUT")
                    .andExpect(jsonPath("$.totalElements").value(2))
                    .andExpect(jsonPath("$.content.length()").value(2))
                    .andExpect(jsonPath("$.content[*].name", containsInAnyOrder("Óleo 10W40", "Pastilha")));
        }

        @Test
        @DisplayName("deve filtrar só pelo período, incluindo o primeiro e o último dia")
        void shouldFilterByPeriodOnly() throws Exception {
            list("movementFrom", "2026-03-01", "movementTo", "2026-03-31")
                    .andExpect(jsonPath("$.totalElements").value(2))
                    .andExpect(jsonPath("$.content[*].name", containsInAnyOrder("Óleo 10W40", "Filtro de ar")));
        }

        @Test
        @DisplayName("deve filtrar só pela data inicial ou só pela final")
        void shouldFilterByOneEnd() throws Exception {
            list("movementFrom", "2026-04-01")
                    .andExpect(jsonPath("$.totalElements").value(2))
                    .andExpect(jsonPath("$.content[*].name", containsInAnyOrder("Vela", "Pastilha")));
            list("movementTo", "2026-02-28")
                    .andExpect(jsonPath("$.totalElements").value(1))
                    .andExpect(jsonPath("$.content[0].name").value("Óleo 10W40"));
        }

        @Test
        @DisplayName("deve exigir o tipo e o período no mesmo movimento")
        void shouldRequireTypeAndPeriodOnTheSameMovement() throws Exception {
            list("movementType", "IN", "movementFrom", "2026-03-01", "movementTo", "2026-03-31")
                    .andExpect(jsonPath("$.totalElements").value(1))
                    .andExpect(jsonPath("$.content[0].name").value("Filtro de ar"));
            list("movementType", "OUT", "movementFrom", "2026-04-01", "movementTo", "2026-04-30")
                    .andExpect(jsonPath("$.totalElements").value(1))
                    .andExpect(jsonPath("$.content[0].name").value("Pastilha"));
            list("movementType", "ADJUSTMENT", "movementFrom", "2026-03-01", "movementTo", "2026-03-31")
                    .andExpect(jsonPath("$.totalElements").value(0));
        }

        @Test
        @DisplayName("deve combinar a movimentação com categoria e situação do estoque")
        void shouldCombineWithOtherFilters() throws Exception {
            list("movementType", "OUT", "categoryId", oils.getId().toString(), "stockSituation", "NORMAL")
                    .andExpect(jsonPath("$.totalElements").value(1))
                    .andExpect(jsonPath("$.content[0].name").value("Óleo 10W40"));
            list("movementType", "OUT", "stockSituation", "ZERO")
                    .andExpect(jsonPath("$.totalElements").value(1))
                    .andExpect(jsonPath("$.content[0].name").value("Pastilha"));
        }

        @Test
        @DisplayName("deve encontrar o produto cujo estoque acabou de ser movimentado pela API")
        void shouldFindProductMovedThroughTheApi() throws Exception {
            mockMvc.perform(authorized(post("/products/" + inactiveBelt.getId() + "/stock"))
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("{\"type\":\"IN\",\"quantity\":5,\"reason\":\"Compra\"}"))
                    .andExpect(status().isCreated());

            String today = LocalDate.now().toString();
            list("movementType", "IN", "movementFrom", today, "movementTo", today)
                    .andExpect(jsonPath("$.totalElements").value(1))
                    .andExpect(jsonPath("$.content[0].name").value("Correia"));
        }

        @Test
        @DisplayName("deve devolver lista vazia para um período sem movimentos")
        void shouldReturnEmptyForPeriodWithoutMovements() throws Exception {
            list("movementFrom", "2025-01-01", "movementTo", "2025-12-31")
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.totalElements").value(0));
        }

        @Test
        @DisplayName("deve recusar a data inicial posterior à final")
        void shouldRejectFromAfterTo() throws Exception {
            list("movementFrom", "2026-03-02", "movementTo", "2026-03-01")
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.message").value("A data inicial de movimentação não pode ser posterior à data final"));
        }

        @ParameterizedTest
        @ValueSource(strings = { "01/03/2026", "2026-13-01", "abc" })
        @DisplayName("deve recusar data fora do formato yyyy-MM-dd")
        void shouldRejectMalformedDate(String value) throws Exception {
            list("movementFrom", value)
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.message").value(INVALID_PARAMETER));
            list("movementTo", value)
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.message").value(INVALID_PARAMETER));
        }

        @Test
        @DisplayName("deve recusar tipo de movimento desconhecido")
        void shouldRejectUnknownMovementType() throws Exception {
            list("movementType", "TRANSFER")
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
            list().andExpect(jsonPath("$.content[0].name").value("Correia"))
                    .andExpect(jsonPath("$.content[1].name").value("Filtro de ar"));
        }

        @Test
        @DisplayName("deve ordenar pelo preço de venda e pelo estoque nos dois sentidos")
        void shouldSortBySalePriceAndStock() throws Exception {
            list("sort", "salePrice,desc")
                    .andExpect(jsonPath("$.content[0].name").value("Correia"))
                    .andExpect(jsonPath("$.content[4].name").value("Vela"));
            list("sort", "stockQuantity,desc")
                    .andExpect(jsonPath("$.content[0].name").value("Óleo 10W40"));
            list("sort", "stockQuantity,asc", "size", "2")
                    .andExpect(jsonPath("$.content[0].stockQuantity").value(0))
                    .andExpect(jsonPath("$.content[1].stockQuantity").value(0));
        }

        @Test
        @DisplayName("deve ordenar pela categoria mantendo os produtos sem categoria por último")
        void shouldSortByCategoryNameKeepingUncategorized() throws Exception {
            list("sort", "category.name,asc")
                    .andExpect(jsonPath("$.totalElements").value(5))
                    .andExpect(jsonPath("$.content[0].categoryName").value("Filtros"))
                    .andExpect(jsonPath("$.content[4].name").value("Pastilha"));
            list("sort", "category.name,desc")
                    .andExpect(jsonPath("$.totalElements").value(5))
                    .andExpect(jsonPath("$.content[0].categoryName").value("Óleos"))
                    .andExpect(jsonPath("$.content[4].name").value("Pastilha"));
        }

        @Test
        @DisplayName("deve ordenar junto com os filtros e paginar")
        void shouldSortWithFiltersAndPaginate() throws Exception {
            list("stockSituation", "LOW", "sort", "name,asc", "size", "2", "page", "1")
                    .andExpect(jsonPath("$.totalElements").value(3))
                    .andExpect(jsonPath("$.content.length()").value(1))
                    .andExpect(jsonPath("$.content[0].name").value("Vela"));
        }

        @ParameterizedTest
        @ValueSource(strings = { "nope", "costPrice", "description", "stockMovements", "category", "category.nope",
                "length(name)" })
        @DisplayName("deve recusar campo de ordenação fora da lista, incluindo o preço de custo")
        void shouldRejectUnknownSortField(String property) throws Exception {
            list("sort", property + ",asc")
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.message").value(SORT_ERROR));
        }
    }

    @Nested
    @DisplayName("histórico de estoque")
    class HistorySorting {

        private Long first;
        private Long second;

        @BeforeEach
        void saveMovements() {
            first = movement(oil, MovementType.IN, LocalDateTime.of(2026, 3, 1, 8, 0)).getId();
            second = movement(oil, MovementType.OUT, LocalDateTime.of(2026, 3, 2, 8, 0)).getId();
        }

        private ResultActions history(String... paramsAndValues) throws Exception {
            var request = authorized(get("/products/" + oil.getId() + "/stock/history"));
            for (int i = 0; i < paramsAndValues.length; i += 2) {
                request.param(paramsAndValues[i], paramsAndValues[i + 1]);
            }
            return mockMvc.perform(request);
        }

        @Test
        @DisplayName("deve manter os movimentos mais recentes primeiro por padrão")
        void shouldKeepNewestFirstByDefault() throws Exception {
            history().andExpect(jsonPath("$.content[0].id").value(second))
                    .andExpect(jsonPath("$.content[1].id").value(first));
        }

        @Test
        @DisplayName("deve ordenar por data e por tipo")
        void shouldSortByCreatedAtAndType() throws Exception {
            history("sort", "createdAt,asc").andExpect(jsonPath("$.content[0].id").value(first));
            history("sort", "type,asc").andExpect(jsonPath("$.content[0].id").value(first));
            history("sort", "type,desc").andExpect(jsonPath("$.content[0].id").value(second));
        }

        @ParameterizedTest
        @ValueSource(strings = { "nope", "reason", "user.passwordHash", "product.costPrice" })
        @DisplayName("deve recusar campo de ordenação fora da lista")
        void shouldRejectUnknownSortField(String property) throws Exception {
            history("sort", property).andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.message").value(SORT_ERROR));
        }
    }

    @Nested
    @DisplayName("categorias")
    class CategorySorting {

        @Test
        @DisplayName("deve manter o nome crescente por padrão e ordenar por nome decrescente")
        void shouldSortByName() throws Exception {
            mockMvc.perform(authorized(get("/categories")))
                    .andExpect(jsonPath("$.content[0].name").value("Filtros"));
            mockMvc.perform(authorized(get("/categories")).param("sort", "name,desc"))
                    .andExpect(jsonPath("$.content[0].name").value("Óleos"));
        }

        @Test
        @DisplayName("deve ordenar por situação e por cadastro")
        void shouldSortByActiveAndCreatedAt() throws Exception {
            categoryRepository.save(Category.builder().name("Antiga").active(false).build());

            mockMvc.perform(authorized(get("/categories")).param("sort", "active,asc"))
                    .andExpect(jsonPath("$.content[0].name").value("Antiga"));
            mockMvc.perform(authorized(get("/categories")).param("sort", "createdAt,desc"))
                    .andExpect(jsonPath("$.content[0].name").value("Antiga"));
        }

        @ParameterizedTest
        @ValueSource(strings = { "nope", "products", "totalProducts", "description" })
        @DisplayName("deve recusar campo de ordenação fora da lista")
        void shouldRejectUnknownSortField(String property) throws Exception {
            mockMvc.perform(authorized(get("/categories")).param("sort", property))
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
                productRepository.deleteAll();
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
            list("categoryId", oils.getId().toString(), "stockSituation", "NORMAL", "movementType", "IN",
                    "movementFrom", "2000-01-01", "movementTo", "2999-12-31", "sort", "category.name,desc")
                    .andExpect(status().isOk());
            return statistics.getPrepareStatementCount();
        }

        private void saveRow(int number) {
            Product product = saveProduct("Produto " + number, oils, "10.00", 20, 1, true);
            movement(product, MovementType.IN, LocalDateTime.of(2026, 3, 10, 8, 0));
        }
    }

    @Nested
    @DisplayName("acesso por perfil")
    class RoleAccess {

        @ParameterizedTest
        @EnumSource(Role.class)
        @DisplayName("deve permitir todos os filtros e a ordenação a qualquer perfil logado")
        void shouldAllowEveryRole(Role role) throws Exception {
            movement(oil, MovementType.OUT, LocalDateTime.of(2026, 3, 10, 8, 0));
            User user = createUser("perfil-" + role.name().toLowerCase() + "@test.com", role);

            mockMvc.perform(get("/products").header("Authorization", bearer(user))
                    .param("categoryId", oils.getId().toString())
                    .param("stockSituation", "NORMAL")
                    .param("movementType", "OUT")
                    .param("movementFrom", "2026-03-10").param("movementTo", "2026-03-10")
                    .param("sort", "category.name,asc"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.totalElements").value(1));
        }

        @Test
        @DisplayName("não deve mostrar o preço de custo ao mecânico nem deixá-lo ordenar por ele")
        void shouldKeepCostHiddenFromMechanic() throws Exception {
            User mechanic = createUser("mecanico@test.com", Role.MECANICO);

            mockMvc.perform(get("/products").header("Authorization", bearer(mechanic))
                    .param("stockSituation", "NORMAL"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.content[0].name").value("Óleo 10W40"))
                    .andExpect(jsonPath("$.content[0].costPrice").doesNotExist());
            mockMvc.perform(get("/products").header("Authorization", bearer(mechanic)).param("sort", "costPrice"))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.message").value(SORT_ERROR));
        }

        @Test
        @DisplayName("não deve listar sem estar logado")
        void shouldRequireAuthentication() throws Exception {
            mockMvc.perform(get("/products").param("stockSituation", "LOW"))
                    .andExpect(status().is4xxClientError());
        }
    }

    private Product saveProduct(String name, Category category, String salePrice, int stock, int minimum,
            boolean active) {
        return productRepository.save(Product.builder()
                .name(name)
                .category(category)
                .costPrice(new BigDecimal("5.00"))
                .salePrice(new BigDecimal(salePrice))
                .stockQuantity(stock)
                .minimumStock(minimum)
                .active(active)
                .build());
    }

    private StockMovement movement(Product product, MovementType type, LocalDateTime createdAt) {
        return stockMovementRepository.save(StockMovement.builder()
                .product(product)
                .type(type)
                .quantity(1)
                .previousQuantity(0)
                .newQuantity(1)
                .createdAt(createdAt)
                .build());
    }
}
