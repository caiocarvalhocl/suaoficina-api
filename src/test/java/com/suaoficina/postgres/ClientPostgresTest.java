package com.suaoficina.postgres;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.util.List;

import static org.hamcrest.Matchers.contains;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;

class ClientPostgresTest extends PostgresQueryTest {

    private static final String PATH = "/clients";

    @BeforeEach
    void saveClients() {
        jdbc.execute("""
                INSERT INTO clients (id, name, document_number, phone, email, city, state, active, created_at)
                VALUES
                    (11, 'Carla', '300.000.000-35', '900', 'c@test.com', 'Santos', 'SP', true, '2026-02-28 23:59:59.999999'),
                    (12, 'Ana', '100.000.000-19', '800', 'a@test.com', 'Campinas', 'MG', true, '2026-03-01 00:00:00'),
                    (13, 'Bruno', '200.000.000-27', '700', 'b@test.com', 'Ribeirao', 'RJ', false, '2026-03-31 23:59:59.999999'),
                    (14, 'Davi', null, null, null, null, null, true, '2026-04-01 00:00:00')
                """);
    }

    @Test
    @DisplayName("deve combinar busca, situacao e periodo inclusivo de cadastro")
    void shouldFilterClients() throws Exception {
        assertRows(PATH, List.of(12, 13), "createdFrom", "2026-03-01", "createdTo", "2026-03-31");
        assertRows(PATH, List.of(12, 13, 14), "createdFrom", "2026-03-01");
        assertRows(PATH, List.of(12, 11), "createdTo", "2026-03-01");
        assertRows(PATH, List.of(13), "active", "false");
        assertRows(PATH, List.of(11), "search", "300");
        assertRows(PATH, List.of(13), "search", "700");
        assertRows(PATH, List.of(12), "search", "ANA", "active", "true",
                "createdFrom", "2026-03-01", "createdTo", "2026-03-31");
        assertRows(PATH, List.of(), "search", "Carla", "createdFrom", "2026-03-01");
    }

    @Test
    void shouldSearchAlphanumericDocumentIgnoringCaseAndFormatting() throws Exception {
        jdbc.update("UPDATE clients SET document_number = ? WHERE id = 11", "12.ABC.345/01DE-35");
        assertRows(PATH, List.of(11), "search", "abc");
        assertRows(PATH, List.of(11), "search", "12abc34501de35");
        assertRows(PATH, List.of(11), "search", "12.abc.345/01de-35");
    }

    @Test
    void shouldReadFiscalFieldsFromPostgres() throws Exception {
        jdbc.update("""
                UPDATE clients SET state_registration = 'ISENTO', icms_taxpayer_indicator = 'NAO_CONTRIBUINTE',
                    street = 'Rua A', number = 'S/N', complement = 'Sala', district = 'Centro',
                    city_code = '3548500', zip_code = '11000000' WHERE id = 11
                """);
        list("/clients/11").andExpect(jsonPath("$.stateRegistration").value("ISENTO"))
                .andExpect(jsonPath("$.icmsTaxpayerIndicator").value("NAO_CONTRIBUINTE"))
                .andExpect(jsonPath("$.cityCode").value("3548500"));
    }

    @ParameterizedTest
    @CsvSource({
            "id, 11 12 13 14, 14 13 12 11",
            "name, 12 13 11 14, 14 11 13 12",
            "documentNumber, 12 13 11 14, 11 13 12 14",
            "phone, 13 12 11 14, 11 12 13 14",
            "email, 12 13 11 14, 11 13 12 14",
            "city, 12 13 11 14, 11 13 12 14",
            "state, 12 13 11 14, 11 13 12 14",
            "active, 13 11 12 14, 14 12 11 13",
            "createdAt, 11 12 13 14, 14 13 12 11"
    })
    @DisplayName("deve ordenar todas as colunas nos dois sentidos")
    void shouldSortClients(String field, String ascending, String descending) throws Exception {
        assertSort(PATH, field, ascending, descending);
    }

    @Test
    @DisplayName("deve paginar os resultados filtrados e ordenados")
    void shouldPaginateClients() throws Exception {
        list(PATH, "active", "true", "sort", "name,desc", "size", "1", "page", "1")
                .andExpect(jsonPath("$.totalElements").value(3))
                .andExpect(jsonPath("$.content[*].id", contains(11)));
    }
}
