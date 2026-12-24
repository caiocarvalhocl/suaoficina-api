package com.suaoficina.shared;

import com.suaoficina.IntegrationTest;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class PageSizeLimitIntegrationTest extends IntegrationTest {

    @ParameterizedTest
    @ValueSource(strings = { "/clients", "/vehicles", "/products", "/categories", "/service-orders", "/users",
            "/payables", "/reports/delinquency", "/sales" })
    @DisplayName("limita o tamanho da página a 100 itens")
    void shouldCapRequestedPageSize(String path) throws Exception {
        mockMvc.perform(authorized(get(path)).param("size", "5000"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.size").value(100));
    }

    @ParameterizedTest
    @ValueSource(strings = { "/clients", "/products" })
    @DisplayName("mantém o tamanho pedido quando está dentro do limite")
    void shouldKeepRequestedPageSizeWithinLimit(String path) throws Exception {
        mockMvc.perform(authorized(get(path)).param("size", "50"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.size").value(50));
    }
}
