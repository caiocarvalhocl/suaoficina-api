package com.suaoficina.fiscal;

import com.suaoficina.IntegrationTest;
import com.suaoficina.client.Client;
import com.suaoficina.product.Product;
import com.suaoficina.user.Role;
import com.suaoficina.workshop.WorkshopSettingsRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;

import java.math.BigDecimal;
import java.util.stream.IntStream;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class FiscalIntegrationTest extends IntegrationTest {

    @Autowired
    private WorkshopSettingsRepository workshopRepository;

    @AfterEach
    void cleanWorkshop() {
        workshopRepository.deleteAll();
    }

    @Test
    void shouldSearchMunicipalitiesAndRespectRoles() throws Exception {
        var operator = bearer(createUser("operator@fiscal.test", Role.OPERADOR));
        var mechanic = bearer(createUser("mechanic@fiscal.test", Role.MECANICO));
        mockMvc.perform(authorized(get("/fiscal/municipalities").param("state", "RS").param("search", "PORTO ALEGRE")))
                .andExpect(status().isOk()).andExpect(jsonPath("$[0].code").value("4314902"));
        mockMvc.perform(get("/fiscal/municipalities").param("state", "RS").header("Authorization", operator))
                .andExpect(status().isOk());
        mockMvc.perform(get("/fiscal/municipalities").param("state", "RS").header("Authorization", mechanic))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/fiscal/municipalities").param("state", "RS")).andExpect(status().isUnauthorized());
        mockMvc.perform(get("/fiscal/readiness").header("Authorization", operator)).andExpect(status().isForbidden());
        mockMvc.perform(get("/fiscal/readiness").header("Authorization", mechanic)).andExpect(status().isForbidden());
        mockMvc.perform(get("/fiscal/readiness")).andExpect(status().isUnauthorized());
    }

    @ParameterizedTest
    @CsvSource({"XX,20", "RS,0", "RS,51"})
    void shouldRejectInvalidMunicipalityFilters(String state, String limit) throws Exception {
        mockMvc.perform(authorized(get("/fiscal/municipalities").param("state", state).param("limit", limit)))
                .andExpect(status().isBadRequest());
    }

    @Test
    void shouldRequireState() throws Exception {
        mockMvc.perform(authorized(get("/fiscal/municipalities"))).andExpect(status().isBadRequest());
    }

    @Test
    void shouldCountAllIncompleteRecordsAndLimitDetails() throws Exception {
        clientRepository.saveAll(IntStream.range(0, 501)
                .mapToObj(index -> Client.builder().name("Cliente " + index).build()).toList());
        clientRepository.save(Client.builder().name("Inactive").active(false).build());
        productRepository.save(Product.builder().name("Inativo").active(false).salePrice(BigDecimal.TEN).build());
        productRepository.save(Product.builder().name("Ativo").salePrice(BigDecimal.TEN).build());
        mockMvc.perform(authorized(get("/fiscal/readiness"))).andExpect(status().isOk())
                .andExpect(jsonPath("$.workshop.ready").value(false))
                .andExpect(jsonPath("$.clients.total").value(501))
                .andExpect(jsonPath("$.clients.ready").value(0))
                .andExpect(jsonPath("$.clients.missing.length()").value(50))
                .andExpect(jsonPath("$.products.total").value(1))
                .andExpect(jsonPath("$.products.ready").value(0));
    }

    @Test
    void shouldSaveFiscalDataAndReportReadiness() throws Exception {
        mockMvc.perform(authorized(put("/workshop")).contentType(MediaType.APPLICATION_JSON).content("""
                {"name":"Oficina","document":"12345678000195","legalName":" Oficina Ltda ","stateRegistration":"ISENTO",
                "municipalRegistration":"ABC123","taxRegime":"SIMPLES_NACIONAL","mei":true,"cnae":"4541206",
                "serviceCode":"14.01","issRate":0,"street":"Rua A","number":"S/N","complement":"Sala 1",
                "district":"Centro","cityCode":"4314902","city":"Porto Alegre","state":"RS","zipCode":"90000-000",
                "defaultCfop":"5102"}
                """)).andExpect(status().isOk()).andExpect(jsonPath("$.legalName").value("Oficina Ltda"))
                .andExpect(jsonPath("$.zipCode").value("90000000")).andExpect(jsonPath("$.fiscalEnvironment").value("SIMULACAO"));
        mockMvc.perform(authorized(get("/workshop"))).andExpect(status().isOk())
                .andExpect(jsonPath("$.mei").value(true)).andExpect(jsonPath("$.defaultCfop").value("5102"));

        String clientBody = """
                {"name":"Cliente","documentNumber":"12345678909","stateRegistration":"ISENTO",
                "icmsTaxpayerIndicator":"NAO_CONTRIBUINTE","street":"Rua A","number":"1","district":"Centro",
                "cityCode":"4314902","city":"Porto Alegre","state":"RS","zipCode":"90000-000","complement":"Sala"}
                """;
        String client = mockMvc.perform(authorized(post("/clients")).contentType(MediaType.APPLICATION_JSON).content(clientBody))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.zipCode").value("90000000"))
                .andExpect(jsonPath("$.stateRegistration").value("ISENTO")).andReturn().getResponse().getContentAsString();
        long clientId = objectMapper.readTree(client).get("id").asLong();
        mockMvc.perform(authorized(get("/clients/{id}", clientId))).andExpect(status().isOk())
                .andExpect(jsonPath("$.cityCode").value("4314902"));

        String productBody = """
                {"name":"Peça","salePrice":10,"costPrice":5,"stockQuantity":1,"ncm":"1234.56.78","cest":"1234567",
                "origin":0,"cfop":"5102","icmsCode":"102","pisCst":"01","cofinsCst":"01","commercialUnit":" un "}
                """;
        String product = mockMvc.perform(authorized(post("/products")).contentType(MediaType.APPLICATION_JSON).content(productBody))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.ncm").value("12345678"))
                .andExpect(jsonPath("$.commercialUnit").value("UN")).andReturn().getResponse().getContentAsString();
        long productId = objectMapper.readTree(product).get("id").asLong();
        var mechanic = bearer(createUser("mechanic@fiscal.test", Role.MECANICO));
        mockMvc.perform(get("/products/{id}", productId).header("Authorization", mechanic)).andExpect(status().isOk())
                .andExpect(jsonPath("$.ncm").value("12345678")).andExpect(jsonPath("$.costPrice").doesNotExist());
        mockMvc.perform(get("/clients/{id}", clientId).header("Authorization", mechanic)).andExpect(status().isForbidden());

        mockMvc.perform(authorized(get("/fiscal/readiness"))).andExpect(status().isOk())
                .andExpect(jsonPath("$.workshop.ready").value(true))
                .andExpect(jsonPath("$.clients.ready").value(1))
                .andExpect(jsonPath("$.products.ready").value(1));

        mockMvc.perform(authorized(put("/workshop")).contentType(MediaType.APPLICATION_JSON).content("{\"name\":\"Oficina\"}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.legalName").doesNotExist())
                .andExpect(jsonPath("$.mei").value(false));
        mockMvc.perform(authorized(put("/clients/{id}", clientId)).contentType(MediaType.APPLICATION_JSON).content("{\"name\":\"Cliente\"}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.cityCode").doesNotExist());
        mockMvc.perform(authorized(put("/products/{id}", productId)).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Peça\",\"salePrice\":10,\"stockQuantity\":1}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.ncm").doesNotExist());
        mockMvc.perform(authorized(get("/fiscal/readiness"))).andExpect(status().isOk())
                .andExpect(jsonPath("$.workshop.ready").value(false))
                .andExpect(jsonPath("$.products.total").value(1)).andExpect(jsonPath("$.products.ready").value(0))
                .andExpect(jsonPath("$.products.missing[0].fields[0]").value("NCM"))
                .andExpect(jsonPath("$.clients.ready").value(0));
    }

    @ParameterizedTest
    @CsvSource({"0000000, RS", "3550308, RS"})
    void shouldRejectUnknownOrMismatchedCity(String code, String state) throws Exception {
        String body = objectMapper.writeValueAsString(java.util.Map.of("name", "Cadastro", "cityCode", code, "state", state));
        mockMvc.perform(authorized(post("/clients")).contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isBadRequest());
        mockMvc.perform(authorized(put("/workshop")).contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isBadRequest());
    }

    @Test
    void shouldRejectInvalidFiscalFields() throws Exception {
        mockMvc.perform(authorized(post("/products")).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Peça\",\"salePrice\":10,\"stockQuantity\":1,\"ncm\":\"ABC\",\"origin\":9}"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.errors.ncm").isString())
                .andExpect(jsonPath("$.errors.origin").isString());
        mockMvc.perform(authorized(post("/clients")).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Cliente\",\"stateRegistration\":\"XYZ\",\"zipCode\":\"123\"}"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.errors.stateRegistration").isString())
                .andExpect(jsonPath("$.errors.zipCode").isString());
        mockMvc.perform(authorized(put("/workshop")).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Oficina\",\"issRate\":5.0001,\"serviceCode\":\"1401\"}"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.errors.issRate").isString())
                .andExpect(jsonPath("$.errors.serviceCode").isString());
    }
}
