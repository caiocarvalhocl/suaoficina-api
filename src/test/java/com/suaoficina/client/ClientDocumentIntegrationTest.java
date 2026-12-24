package com.suaoficina.client;

import com.suaoficina.IntegrationTest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.http.MediaType;

import java.util.Map;

import static com.suaoficina.shared.TestDocuments.*;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class ClientDocumentIntegrationTest extends IntegrationTest {

    @Test
    void shouldCreateAndChangeValidDocument() throws Exception {
        mockMvc.perform(authorized(post("/clients")).contentType(MediaType.APPLICATION_JSON)
                        .content(request(CPF)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.documentNumber").value(MASKED_CPF));
        Client client = clientRepository.findAll().getFirst();
        mockMvc.perform(authorized(put("/clients/" + client.getId())).contentType(MediaType.APPLICATION_JSON)
                        .content(request(MASKED_CNPJ)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.documentNumber").value(MASKED_CNPJ));
        assertThat(clientRepository.findById(client.getId()).orElseThrow().getDocumentNumber()).isEqualTo(MASKED_CNPJ);
    }

    @Test
    void shouldCreateSearchAndRejectDuplicateAlphanumericDocument() throws Exception {
        mockMvc.perform(authorized(post("/clients")).contentType(MediaType.APPLICATION_JSON)
                        .content(request("12.abc.345/01de-35")))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.documentNumber").value(MASKED_ALPHANUMERIC_CNPJ));
        Client client = clientRepository.findAll().getFirst();
        assertThat(client.getDocumentNumber()).isEqualTo(MASKED_ALPHANUMERIC_CNPJ);
        for (String search : new String[]{"abc", "12.abc.345/01de-35", "12abc34501de35", ALPHANUMERIC_CNPJ}) {
            mockMvc.perform(authorized(get("/clients")).param("search", search))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.totalElements").value(1))
                    .andExpect(jsonPath("$.content[0].documentNumber").value(MASKED_ALPHANUMERIC_CNPJ));
        }
        mockMvc.perform(authorized(post("/clients")).contentType(MediaType.APPLICATION_JSON)
                        .content(request(ALPHANUMERIC_CNPJ)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("CNPJ já cadastrado em outro cliente"));
        Client other = clientRepository.save(Client.builder().name("Other").build());
        mockMvc.perform(authorized(put("/clients/" + other.getId())).contentType(MediaType.APPLICATION_JSON)
                        .content(request("12abc34501de35")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("CNPJ já cadastrado em outro cliente"));
        assertThat(clientRepository.findById(other.getId()).orElseThrow().getDocumentNumber()).isNull();
        mockMvc.perform(authorized(put("/clients/" + client.getId())).contentType(MediaType.APPLICATION_JSON)
                        .content(request("12abc34501de35")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.documentNumber").value(MASKED_ALPHANUMERIC_CNPJ));
        assertThat(clientRepository.count()).isEqualTo(2);
    }

    @ParameterizedTest
    @ValueSource(strings = {"12345678900", "12345678000196", "11111111111", "1234567890",
            "12ABC34501DE36", "12ABC34501DE3A", "A2345678909", "AAAAAAAAAAAA45"})
    void shouldRejectInvalidDocumentOnCreateAndUpdate(String document) throws Exception {
        mockMvc.perform(authorized(post("/clients")).contentType(MediaType.APPLICATION_JSON)
                        .content(request(document)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("CPF ou CNPJ inválido"));
        assertThat(clientRepository.count()).isZero();
        Client client = clientRepository.save(Client.builder().name("Original").documentNumber(MASKED_CPF).build());
        mockMvc.perform(authorized(put("/clients/" + client.getId())).contentType(MediaType.APPLICATION_JSON)
                        .content(request(document)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("CPF ou CNPJ inválido"));
        Client stored = clientRepository.findById(client.getId()).orElseThrow();
        assertThat(stored.getDocumentNumber()).isEqualTo(MASKED_CPF);
        assertThat(stored.getName()).isEqualTo("Original");
    }

    @ParameterizedTest
    @CsvSource({"123.456.789-00, 12345678900", "123.456.789-00, 123.456.789-00",
            "12345678900, 12345678900", "12345678900, 123.456.789-00"})
    void shouldRetainUnchangedLegacyDocument(String storedDocument, String document) throws Exception {
        Client client = clientRepository.save(Client.builder().name("Original").documentNumber(storedDocument).build());
        mockMvc.perform(authorized(put("/clients/" + client.getId())).contentType(MediaType.APPLICATION_JSON)
                        .content(request(document)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Atualizado"))
                .andExpect(jsonPath("$.documentNumber").value(storedDocument));
        assertThat(clientRepository.findById(client.getId()).orElseThrow().getName()).isEqualTo("Atualizado");
    }

    private String request(String document) throws Exception {
        return objectMapper.writeValueAsString(Map.of("name", "Atualizado", "documentNumber", document));
    }
}
