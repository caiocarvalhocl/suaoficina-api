package com.suaoficina.workshop;

import com.suaoficina.IntegrationTest;
import com.suaoficina.user.Role;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;

import java.util.HashMap;
import java.util.Map;
import java.util.stream.Stream;

import static com.suaoficina.shared.TestDocuments.ALPHANUMERIC_CNPJ;
import static com.suaoficina.shared.TestDocuments.CNPJ;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class WorkshopIntegrationTest extends IntegrationTest {

    @Autowired
    private WorkshopSettingsRepository repository;

    @Autowired
    private JdbcTemplate jdbc;

    @AfterEach
    void cleanWorkshop() {
        repository.deleteAll();
    }

    @Test
    void shouldReturnNullFieldsWhenUnconfigured() throws Exception {
        mockMvc.perform(authorized(get("/workshop")))
                .andExpect(status().isOk())
                .andExpect(content().json("""
                        {"name":null,"document":null,"phone":null,"email":null,"address":null,"city":null,"state":null}
                        """, false));
        assertThat(repository.count()).isZero();
    }

    @Test
    void shouldCreateAndReplaceSingleton() throws Exception {
        String first = """
                {"name":"Oficina","document":"12.345.678/0001-95","phone":"(11) 1234-5678",
                 "email":"oficina@example.test","address":"Rua A","city":"São Paulo","state":"SP"}
                """;
        mockMvc.perform(authorized(put("/workshop")).contentType(MediaType.APPLICATION_JSON).content(first))
                .andExpect(status().isOk())
                .andExpect(content().json("""
                        {"name":"Oficina","document":"12345678000195","phone":"(11) 1234-5678",
                         "email":"oficina@example.test","address":"Rua A","city":"São Paulo","state":"SP"}
                        """, false));
        assertThat(repository.count()).isEqualTo(1);
        assertThat(repository.findById(1L)).isPresent();

        mockMvc.perform(authorized(put("/workshop")).contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name":"Nova oficina","document":"123.456.789-09"}
                                """))
                .andExpect(status().isOk())
                .andExpect(content().json("""
                        {"name":"Nova oficina","document":"12345678909","phone":null,"email":null,
                         "address":null,"city":null,"state":null}
                        """, false));
        assertThat(repository.count()).isEqualTo(1);
        mockMvc.perform(authorized(get("/workshop")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Nova oficina"))
                .andExpect(jsonPath("$.document").value("12345678909"));
    }

    @ParameterizedTest
    @ValueSource(strings = {ALPHANUMERIC_CNPJ, "12.abc.345/01de-35"})
    void shouldSaveAlphanumericCnpj(String document) throws Exception {
        String request = objectMapper.writeValueAsString(Map.of("name", "Oficina", "document", document));
        mockMvc.perform(authorized(put("/workshop")).contentType(MediaType.APPLICATION_JSON).content(request))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.document").value(ALPHANUMERIC_CNPJ));
        assertThat(repository.findById(1L).orElseThrow().getDocument()).isEqualTo(ALPHANUMERIC_CNPJ);
        mockMvc.perform(authorized(get("/workshop")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.document").value(ALPHANUMERIC_CNPJ));
    }

    @Test
    void shouldNormalizeFields() throws Exception {
        mockMvc.perform(authorized(put("/workshop")).contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name":"  Oficina  ","document":" 123.456.789-09 ","phone":"  1234  ",
                                 "email":"  oficina@example.test  ","address":"   ","city":"  Recife  ","state":" PE "}
                                """))
                .andExpect(status().isOk())
                .andExpect(content().json("""
                        {"name":"Oficina","document":"12345678909","phone":"1234",
                         "email":"oficina@example.test","address":null,"city":"Recife","state":"PE"}
                        """, false));

        mockMvc.perform(authorized(put("/workshop")).contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name":"Oficina","document":"  ","phone":"","email":" ","address":"",
                                 "city":" ","state":""}
                                """))
                .andExpect(status().isOk())
                .andExpect(content().json("""
                        {"name":"Oficina","document":null,"phone":null,"email":null,"address":null,"city":null,"state":null}
                        """, false));
    }

    @ParameterizedTest
    @ValueSource(strings = {"12345678900", "12345678000196", "11111111111", "00000000000000",
            "12ABC34501DE36", "AAAAAAAAAAAA45"})
    void shouldRejectInvalidCheckDigitsOnCreateAndUpdate(String document) throws Exception {
        String request = objectMapper.writeValueAsString(Map.of("name", "Nova oficina", "document", document));
        mockMvc.perform(authorized(put("/workshop")).contentType(MediaType.APPLICATION_JSON).content(request))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("CPF ou CNPJ inválido"));
        assertThat(repository.count()).isZero();

        jdbc.update("INSERT INTO workshop_settings (id, name, document) VALUES (1, 'Oficina', ?)",
                CNPJ);
        mockMvc.perform(authorized(put("/workshop")).contentType(MediaType.APPLICATION_JSON).content(request))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("CPF ou CNPJ inválido"));
        WorkshopSettings stored = repository.findById(1L).orElseThrow();
        assertThat(stored.getName()).isEqualTo("Oficina");
        assertThat(stored.getDocument()).isEqualTo(CNPJ);
    }

    @ParameterizedTest
    @ValueSource(strings = {"12345678900", "123.456.789-00"})
    void shouldRetainUnchangedLegacyDocument(String document) throws Exception {
        jdbc.update("INSERT INTO workshop_settings (id, name, document) VALUES (1, 'Oficina', '12345678900')");
        String request = objectMapper.writeValueAsString(Map.of("name", "Nova oficina", "document", document));
        mockMvc.perform(authorized(put("/workshop")).contentType(MediaType.APPLICATION_JSON).content(request))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Nova oficina"))
                .andExpect(jsonPath("$.document").value("12345678900"));
        assertThat(repository.findById(1L).orElseThrow().getName()).isEqualTo("Nova oficina");
    }

    @ParameterizedTest
    @MethodSource("invalidFields")
    void shouldRejectInvalidFields(String field, String value) throws Exception {
        Map<String, String> request = new HashMap<>();
        request.put("name", "Oficina");
        request.put(field, value);
        mockMvc.perform(authorized(put("/workshop")).contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors." + field).isString());
        assertThat(repository.count()).isZero();
    }

    static Stream<Arguments> invalidFields() {
        return Stream.of(
                Arguments.of("name", null),
                Arguments.of("name", "   "),
                Arguments.of("name", "a".repeat(121)),
                Arguments.of("document", "1234567890"),
                Arguments.of("document", "123456789012345"),
                Arguments.of("document", "A12345678909"),
                Arguments.of("document", "12ABC34501DE3A"),
                Arguments.of("phone", "1".repeat(21)),
                Arguments.of("email", "invalid"),
                Arguments.of("email", "a".repeat(60) + "@" + "b".repeat(60) + ".test"),
                Arguments.of("address", "a".repeat(201)),
                Arguments.of("city", "a".repeat(81)),
                Arguments.of("state", "SPX"),
                Arguments.of("state", "sp"),
                Arguments.of("state", "XX"));
    }

    @ParameterizedTest
    @EnumSource(value = Role.class, names = {"OPERADOR", "MECANICO"})
    void shouldAllowReadAndRejectWriteForNonAdmins(Role role) throws Exception {
        String token = bearer(createUser(role.name().toLowerCase() + "@example.test", role));
        mockMvc.perform(get("/workshop").header("Authorization", token))
                .andExpect(status().isOk());
        mockMvc.perform(put("/workshop").header("Authorization", token)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"name\":\"Oficina\"}"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.message").value("Você não tem permissão para acessar este recurso"));
        mockMvc.perform(put("/workshop").header("Authorization", token)
                        .contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.message").value("Você não tem permissão para acessar este recurso"));
        assertThat(repository.count()).isZero();
    }

    @Test
    void shouldRejectRequestsWithoutToken() throws Exception {
        mockMvc.perform(get("/workshop"))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(put("/workshop").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Oficina\"}"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void shouldEnforceSingletonConstraint() {
        jdbc.update("INSERT INTO workshop_settings (id, name) VALUES (1, 'Oficina')");
        assertThatThrownBy(() -> jdbc.update("INSERT INTO workshop_settings (id, name) VALUES (2, 'Outra')"))
                .isInstanceOf(DataIntegrityViolationException.class);
        assertThatThrownBy(() -> jdbc.update("INSERT INTO workshop_settings (id, name) VALUES (1, 'Outra')"))
                .isInstanceOf(DataIntegrityViolationException.class);
        assertThat(repository.count()).isEqualTo(1);
    }
}
