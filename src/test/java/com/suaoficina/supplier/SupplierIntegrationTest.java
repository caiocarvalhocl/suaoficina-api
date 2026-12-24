package com.suaoficina.supplier;

import com.suaoficina.IntegrationTest;
import com.suaoficina.product.Product;
import com.suaoficina.user.Role;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;

import java.math.BigDecimal;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;
import static org.assertj.core.api.Assertions.assertThat;

class SupplierIntegrationTest extends IntegrationTest {

    @Test
    @DisplayName("deve normalizar documento, pesquisar e impedir nomes ativos duplicados")
    void shouldManageSuppliers() throws Exception {
        var operator = createUser("operator@test.com", Role.OPERADOR);
        String response = mockMvc.perform(post("/suppliers").header("Authorization", bearer(operator))
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"name":"Moto Peças","document":"52998224725","phone":"11999999999","email":"moto@example.com"}
                        """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.document").value("529.982.247-25"))
                .andReturn().getResponse().getContentAsString();
        long id = objectMapper.readTree(response).get("id").asLong();

        mockMvc.perform(authorized(get("/suppliers")).param("search", "52998224725"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.totalElements").value(1));
        mockMvc.perform(authorized(post("/suppliers")).contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\":\" moto  peças \"}"))
                .andExpect(status().isBadRequest());
        mockMvc.perform(authorized(patch("/suppliers/" + id + "/toggle-status")))
                .andExpect(status().isOk()).andExpect(jsonPath("$.active").value(false));
        mockMvc.perform(authorized(post("/suppliers")).contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\":\"Moto Peças\"}"))
                .andExpect(status().isCreated());
        mockMvc.perform(authorized(patch("/suppliers/" + id + "/toggle-status")))
                .andExpect(status().isBadRequest());
        mockMvc.perform(authorized(get("/suppliers/count"))).andExpect(status().isOk())
                .andExpect(content().string("1"));
        assertThat(auditEvents.findAll()).anySatisfy(event -> {
            assertThat(event.getEvent()).isEqualTo("SUPPLIER_DEACTIVATED");
            assertThat(event.getDetails()).isEqualTo("supplierId=" + id);
        });
    }

    @Test
    @DisplayName("deve normalizar CNPJ alfanumérico e impedir documento repetido mesmo inativo")
    void shouldRejectDuplicateAlphanumericDocument() throws Exception {
        String body = "{\"name\":\"Moto\",\"document\":\"12abc34501de35\"}";
        String response = mockMvc.perform(authorized(post("/suppliers")).contentType(MediaType.APPLICATION_JSON)
                .content(body)).andExpect(status().isCreated())
                .andExpect(jsonPath("$.document").value("12.ABC.345/01DE-35"))
                .andReturn().getResponse().getContentAsString();
        long id = objectMapper.readTree(response).get("id").asLong();
        mockMvc.perform(authorized(patch("/suppliers/" + id + "/toggle-status")))
                .andExpect(status().isOk());
        mockMvc.perform(authorized(post("/suppliers")).contentType(MediaType.APPLICATION_JSON)
                .content(body.replace("Moto", "Peças")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("CPF ou CNPJ já cadastrado em outro fornecedor"));
    }

    @Test
    @DisplayName("deve negar acesso de mecânico a fornecedores")
    void shouldDenyMechanic() throws Exception {
        var mechanic = createUser("mechanic@test.com", Role.MECANICO);
        for (var request : java.util.List.of(get("/suppliers"), get("/suppliers/1"), get("/suppliers/count"),
                post("/suppliers").contentType(MediaType.APPLICATION_JSON).content("{\"name\":\"Moto\"}"),
                put("/suppliers/1").contentType(MediaType.APPLICATION_JSON).content("{\"name\":\"Moto\"}"),
                patch("/suppliers/1/toggle-status"))) {
            mockMvc.perform(request.header("Authorization", bearer(mechanic))).andExpect(status().isForbidden());
        }
    }

    @Test
    @DisplayName("deve registrar dados de compra atualizando o custo do produto e ocultá-los do mecânico")
    void shouldRecordPurchase() throws Exception {
        var supplier = supplierRepository.save(Supplier.builder().name("Moto").build());
        var product = productRepository.save(Product.builder().name("Óleo").salePrice(new BigDecimal("40.00"))
                .costPrice(new BigDecimal("20.00")).stockQuantity(10).build());
        String url = "/products/" + product.getId() + "/stock";
        String purchase = """
                {"type":"IN","quantity":2,"supplierId":%d,"unitCost":25.50,"invoiceNumber":"NF 123"}
                """.formatted(supplier.getId());
        mockMvc.perform(authorized(post(url)).contentType(MediaType.APPLICATION_JSON).content(purchase))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.supplierId").value(supplier.getId()))
                .andExpect(jsonPath("$.supplierName").value("Moto"))
                .andExpect(jsonPath("$.unitCost").value(25.50)).andExpect(jsonPath("$.invoiceNumber").value("NF 123"))
                .andExpect(jsonPath("$.costPriceBefore").value(20.00))
                .andExpect(jsonPath("$.costPriceAfter").value(20.92));
        assertThat(productRepository.findById(product.getId()).orElseThrow().getCostPrice()).isEqualByComparingTo("20.92");

        var mechanic = createUser("mechanic@test.com", Role.MECANICO);
        mockMvc.perform(get(url + "/history").header("Authorization", bearer(mechanic)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.content[0].supplierId").doesNotExist())
                .andExpect(jsonPath("$.content[0].unitCost").doesNotExist())
                .andExpect(jsonPath("$.content[0].costPriceBefore").doesNotExist())
                .andExpect(jsonPath("$.content[0].costPriceAfter").doesNotExist())
                .andExpect(jsonPath("$.content[0].invoiceNumber").doesNotExist());
        mockMvc.perform(get(url + "/history").header("Authorization", bearer(mechanic))
                .param("supplierId", supplier.getId().toString())).andExpect(status().isForbidden());
        mockMvc.perform(authorized(get(url + "/history")).param("supplierId", supplier.getId().toString()))
                .andExpect(status().isOk()).andExpect(jsonPath("$.totalElements").value(1));
        mockMvc.perform(authorized(get(url + "/history")).param("supplierId", "99999999"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.totalElements").value(0));
        for (String type : java.util.List.of("OUT", "ADJUSTMENT")) {
            mockMvc.perform(authorized(post(url)).contentType(MediaType.APPLICATION_JSON)
                    .content(purchase.replace("IN", type)))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.message").value("Fornecedor, custo e documento só valem em entradas"));
        }
        supplier.setActive(false);
        supplierRepository.save(supplier);
        mockMvc.perform(authorized(post(url)).contentType(MediaType.APPLICATION_JSON).content(purchase))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.message").value("Fornecedor inativo"));
        mockMvc.perform(authorized(post(url)).contentType(MediaType.APPLICATION_JSON)
                .content(purchase.replace("\"supplierId\":" + supplier.getId(), "\"supplierId\":99999999")))
                .andExpect(status().isNotFound());
        mockMvc.perform(authorized(get(url + "/history"))).andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].supplierName").value("Moto"));
    }
}
