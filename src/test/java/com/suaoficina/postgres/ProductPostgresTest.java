package com.suaoficina.postgres;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.util.List;

import static org.hamcrest.Matchers.contains;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;

class ProductPostgresTest extends PostgresQueryTest {

    private static final String PATH = "/products";
    private static final String HISTORY = PATH + "/11/stock/history";

    @BeforeEach
    void saveProducts() {
        jdbc.execute("""
                INSERT INTO categories (id, name, active, created_at)
                VALUES (11, 'Zulu', true, '2026-03-01'), (12, 'Alpha', false, '2026-03-02');
                INSERT INTO products (id, name, category_id, barcode, sale_price, stock_quantity,
                    minimum_stock, unit, active, created_at)
                VALUES
                    (11, 'Brake', 11, '200', 20, 0, 2, 'UN', true, '2026-03-01'),
                    (12, 'Air', 12, '100', 10, 3, 3, 'BOX', true, '2026-03-02'),
                    (13, 'Chain', null, null, 30, 9, 1, 'UN', true, '2026-03-03'),
                    (14, 'Disc', 11, '400', 40, 0, 2, 'UN', false, '2026-03-04');
                INSERT INTO stock_movements (id, product_id, type, quantity, previous_quantity, new_quantity, created_at)
                VALUES
                    (21, 11, 'IN', 1, 0, 1, '2026-03-01 00:00:00'),
                    (22, 11, 'IN', 2, 1, 3, '2026-03-31 23:59:59.999999'),
                    (23, 11, 'OUT', 3, 3, 0, '2026-04-01 00:00:00'),
                    (24, 12, 'OUT', 1, 4, 3, '2026-03-31 23:59:59.999999'),
                    (25, 13, 'IN', 10, 0, 10, '2026-02-28 23:59:59.999999'),
                    (26, 13, 'ADJUSTMENT', 9, 10, 9, '2026-03-15 12:00:00')
                """);
    }

    @Test
    @DisplayName("deve filtrar categoria, busca e situacao do estoque")
    void shouldFilterStock() throws Exception {
        assertRows(PATH, List.of(11, 14), "categoryId", "11");
        assertRows(PATH, List.of(12, 11), "stockSituation", "LOW");
        assertRows(PATH, List.of(11, 14), "stockSituation", "ZERO");
        assertRows(PATH, List.of(13), "stockSituation", "NORMAL");
        assertRows(PATH, List.of(14), "active", "false");
        assertRows(PATH, List.of(11), "search", "200");
        assertRows(PATH, List.of(11), "categoryId", "11", "stockSituation", "LOW", "active", "true",
                "search", "BRAKE");
        assertRows(PATH, List.of(), "categoryId", "11", "stockSituation", "NORMAL");
    }

    @Test
    void shouldReadFiscalFieldsFromPostgres() throws Exception {
        jdbc.update("""
                UPDATE products SET ncm = '12345678', cest = '1234567', origin = 0, cfop = '5102',
                    icms_code = '102', pis_cst = '01', cofins_cst = '01', commercial_unit = 'UN' WHERE id = 11
                """);
        list("/products/11").andExpect(jsonPath("$.ncm").value("12345678"))
                .andExpect(jsonPath("$.origin").value(0))
                .andExpect(jsonPath("$.icmsCode").value("102"));
    }

    @Test
    @DisplayName("deve filtrar tipo e periodo na mesma movimentacao sem duplicar produtos")
    void shouldFilterMovements() throws Exception {
        assertRows(PATH, List.of(11, 13), "movementType", "IN");
        assertRows(PATH, List.of(12, 11), "movementType", "OUT");
        assertRows(PATH, List.of(13), "movementType", "ADJUSTMENT");
        assertRows(PATH, List.of(12, 11, 13), "movementFrom", "2026-03-01", "movementTo", "2026-03-31");
        assertRows(PATH, List.of(12, 11, 13), "movementFrom", "2026-03-01");
        assertRows(PATH, List.of(11, 13), "movementTo", "2026-03-01");
        assertRows(PATH, List.of(11), "movementType", "IN", "movementFrom", "2026-03-01", "movementTo", "2026-03-31");
        assertRows(PATH, List.of(11), "movementType", "IN", "movementFrom", "2026-03-01", "movementTo", "2026-03-31",
                "categoryId", "11", "stockSituation", "LOW", "active", "true", "search", "Brake");
        assertRows(PATH, List.of(), "movementType", "IN", "movementFrom", "2026-03-01", "categoryId", "12");
    }

    @ParameterizedTest
    @CsvSource({
            "id, 11 12 13 14, 14 13 12 11",
            "name, 12 11 13 14, 14 13 11 12",
            "barcode, 12 11 14 13, 14 11 12 13",
            "salePrice, 12 11 13 14, 14 13 11 12",
            "stockQuantity, 11 14 12 13, 13 12 14 11",
            "minimumStock, 13 11 14 12, 12 14 11 13",
            "unit, 12 11 13 14, 14 13 11 12",
            "active, 14 11 12 13, 13 12 11 14",
            "createdAt, 11 12 13 14, 14 13 12 11",
            "category.name, 12 11 14 13, 14 11 12 13"
    })
    @DisplayName("deve ordenar todas as colunas de produtos nos dois sentidos")
    void shouldSortProducts(String field, String ascending, String descending) throws Exception {
        assertSort(PATH, field, ascending, descending);
    }

    @ParameterizedTest
    @CsvSource({
            "id, 21 22 23, 23 22 21",
            "createdAt, 21 22 23, 23 22 21",
            "type, 21 22 23, 23 22 21",
            "quantity, 21 22 23, 23 22 21",
            "previousQuantity, 21 22 23, 23 22 21",
            "newQuantity, 23 21 22, 22 21 23"
    })
    @DisplayName("deve ordenar todas as colunas do historico de estoque")
    void shouldSortStockHistory(String field, String ascending, String descending) throws Exception {
        assertSort(HISTORY, field, ascending, descending);
    }

    @ParameterizedTest
    @CsvSource({
            "id, 11 12, 12 11",
            "name, 12 11, 11 12",
            "active, 12 11, 11 12",
            "createdAt, 11 12, 12 11"
    })
    @DisplayName("deve ordenar todas as colunas de categorias")
    void shouldSortCategories(String field, String ascending, String descending) throws Exception {
        assertSort("/categories", field, ascending, descending);
    }

    @Test
    @DisplayName("deve paginar produtos filtrados por movimentacao e estoque")
    void shouldPaginateProducts() throws Exception {
        list(PATH, "movementFrom", "2026-03-01", "movementTo", "2026-03-31",
                "stockSituation", "LOW", "sort", "salePrice,desc", "size", "1", "page", "1")
                .andExpect(jsonPath("$.totalElements").value(2))
                .andExpect(jsonPath("$.content[*].id", contains(12)));
        assertRows("/categories", List.of(11), "active", "true", "search", "ZUL");
    }
}
