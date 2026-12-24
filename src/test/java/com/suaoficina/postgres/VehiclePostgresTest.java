package com.suaoficina.postgres;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.util.List;

import static org.hamcrest.Matchers.contains;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;

class VehiclePostgresTest extends PostgresQueryTest {

    private static final String PATH = "/vehicles";

    @BeforeEach
    void saveVehicles() {
        jdbc.execute("""
                INSERT INTO clients (id, name) VALUES (11, 'Ana'), (12, 'Bruno');
                INSERT INTO vehicles (id, client_id, license_plate, brand, model, "year", color,
                    current_mileage, active, created_at, revision_interval_months, revision_interval_km)
                VALUES
                    (11, 11, 'AAA1111', 'Honda', 'CG', '2020', 'Red', 1000, true, '2026-02-28 23:59:59.999999', 3, null),
                    (12, 11, 'BBB2222', 'Yamaha', 'Fazer', '2019', 'Blue', 3000, true, '2026-03-01 00:00:00', null, 500),
                    (13, 12, 'CCC3333', 'Honda', 'Biz', '2020', 'Black', 2000, false, '2026-03-31 23:59:59.999999', 3, 500),
                    (14, 12, 'DDD4444', 'Yamaha', 'MT', null, null, null, true, '2026-04-01 00:00:00', 3, null)
                """);
    }

    @Test
    @DisplayName("deve filtrar por marca, modelo, ano, cliente, cadastro, busca e situacao")
    void shouldFilterVehicles() throws Exception {
        assertRows(PATH, List.of(11, 13), "brand", " hond ");
        assertRows(PATH, List.of(12), "model", "FAZER");
        assertRows(PATH, List.of(11, 13), "year", "2020");
        assertRows(PATH, List.of(), "year", "202");
        assertRows(PATH, List.of(11, 12), "clientId", "11");
        assertRows(PATH, List.of(12, 13), "createdFrom", "2026-03-01", "createdTo", "2026-03-31");
        assertRows(PATH, List.of(12, 13, 14), "createdFrom", "2026-03-01");
        assertRows(PATH, List.of(11, 12), "createdTo", "2026-03-01");
        assertRows(PATH, List.of(13), "active", "false");
        assertRows(PATH, List.of(13), "brand", "Honda", "model", "biz", "year", "2020",
                "search", "CCC", "active", "false", "clientId", "12",
                "createdFrom", "2026-03-01", "createdTo", "2026-03-31");
        assertRows(PATH, List.of(), "brand", "Honda", "year", "2019");
    }

    @ParameterizedTest
    @CsvSource({
            "id, 11 12 13 14, 14 13 12 11",
            "licensePlate, 11 12 13 14, 14 13 12 11",
            "brand, 11 13 12 14, 14 12 13 11",
            "model, 13 11 12 14, 14 12 11 13",
            "year, 12 11 13 14, 13 11 12 14",
            "color, 13 12 11 14, 11 12 13 14",
            "currentMileage, 11 13 12 14, 12 13 11 14",
            "active, 13 11 12 14, 14 12 11 13",
            "createdAt, 11 12 13 14, 14 13 12 11",
            "client.name, 11 12 13 14, 14 13 12 11"
    })
    @DisplayName("deve ordenar todas as colunas nos dois sentidos")
    void shouldSortVehicles(String field, String ascending, String descending) throws Exception {
        assertSort(PATH, field, ascending, descending);
    }

    @Test
    @DisplayName("deve paginar com filtro e ordenacao por ano")
    void shouldPaginateVehicles() throws Exception {
        list(PATH, "brand", "Honda", "sort", "year,desc", "size", "1", "page", "1")
                .andExpect(jsonPath("$.totalElements").value(2))
                .andExpect(jsonPath("$.content[*].id", contains(11)));
    }

    @Test
    @DisplayName("deve listar revisoes por tempo ou quilometragem considerando a ultima OS")
    void shouldFindDueRevisions() throws Exception {
        jdbc.execute("""
                INSERT INTO service_orders (id, client_id, vehicle_id, user_id, status, entry_mileage, completed_at)
                VALUES
                    (21, 11, 11, 1, 'COMPLETED', 900, '2026-03-15 10:00:00'),
                    (22, 11, 12, 1, 'COMPLETED', 1000, '2026-06-01 10:00:00'),
                    (23, 11, 12, 1, 'COMPLETED', 2500, '2026-06-10 10:00:00'),
                    (24, 12, 13, 1, 'COMPLETED', 1000, '2026-01-01 10:00:00'),
                    (25, 12, 14, 1, 'COMPLETED', null, '2026-03-16 10:00:00')
                """);
        list(PATH + "/revision-due", "size", "1", "page", "0")
                .andExpect(jsonPath("$.totalElements").value(2))
                .andExpect(jsonPath("$.content[*].vehicleId", contains(11)))
                .andExpect(jsonPath("$.content[0].lastServiceOrderId").value(21));
        list(PATH + "/revision-due", "size", "1", "page", "1", "sort", "vehicleId,desc")
                .andExpect(jsonPath("$.totalElements").value(2))
                .andExpect(jsonPath("$.content[*].vehicleId", contains(12)))
                .andExpect(jsonPath("$.content[0].lastServiceOrderId").value(23));
    }
}
