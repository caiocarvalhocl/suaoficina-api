package com.suaoficina.product;

import com.suaoficina.IntegrationTest;
import com.suaoficina.category.Category;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;

import java.math.BigDecimal;

import static org.hamcrest.Matchers.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class ProductIntegrationTest extends IntegrationTest {

    private Product product;
    private Category category;

    @BeforeEach
    void setUp() {
        category = Category.builder()
                .name("Óleo")
                .active(true)
                .build();
        categoryRepository.save(category);

        product = Product.builder()
                .name("Óleo 10W40")
                .barcode("7891234567890")
                .category(category)
                .costPrice(new BigDecimal("25.00"))
                .salePrice(new BigDecimal("45.00"))
                .stockQuantity(50)
                .minimumStock(10)
                .unit("UN")
                .active(true)
                .build();
        productRepository.save(product);
    }

    @Nested
    @DisplayName("GET /products")
    class FindAll {

        @Test
        @DisplayName("deve listar produtos")
        void shouldListProducts() throws Exception {
            mockMvc.perform(authorized(get("/products"))
                    )
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.content", hasSize(1)))
                    .andExpect(jsonPath("$.content[0].name", is("Óleo 10W40")));
        }

        @Test
        @DisplayName("deve filtrar por busca")
        void shouldFilterBySearch() throws Exception {
            mockMvc.perform(authorized(get("/products"))
                    .param("search", "10W40")
                    )
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.content", hasSize(1)));
        }
    }

    @Nested
    @DisplayName("GET /products/{id}")
    class FindById {

        @Test
        @DisplayName("deve retornar produto")
        void shouldReturnProductById() throws Exception {
            mockMvc.perform(authorized(get("/products/" + product.getId()))
                    )
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.name", is("Óleo 10W40")))
                    .andExpect(jsonPath("$.categoryName", is("Óleo")))
                    .andExpect(jsonPath("$.lowStock", is(false)));
        }
    }

    @Nested
    @DisplayName("GET /products/barcode/{barcode}")
    class FindByBarcode {

        @Test
        @DisplayName("deve buscar por código de barras")
        void shouldFindByBarcode() throws Exception {
            mockMvc.perform(authorized(get("/products/barcode/7891234567890"))
                    )
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.name", is("Óleo 10W40")));
        }
    }

    @Nested
    @DisplayName("GET /products/low-stock")
    class LowStock {

        @Test
        @DisplayName("deve listar produtos com estoque baixo")
        void shouldListLowStockProducts() throws Exception {
            Product lowStock = Product.builder()
                    .name("Produto Baixo")
                    .salePrice(new BigDecimal("10.00"))
                    .stockQuantity(2)
                    .minimumStock(5)
                    .unit("UN")
                    .active(true)
                    .build();
            productRepository.save(lowStock);

            mockMvc.perform(authorized(get("/products/low-stock"))
                    )
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$", hasSize(1)))
                    .andExpect(jsonPath("$[0].name", is("Produto Baixo")));
        }
    }

    @Nested
    @DisplayName("POST /products")
    class Create {

        @Test
        @DisplayName("deve criar produto")
        void shouldCreateProduct() throws Exception {
            ProductRequest request = ProductRequest.builder()
                    .name("Filtro de Óleo")
                    .barcode("7891234567891")
                    .categoryId(category.getId())
                    .salePrice(new BigDecimal("35.00"))
                    .stockQuantity(30)
                    .minimumStock(5)
                    .build();

            mockMvc.perform(authorized(post("/products"))
                    
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(objectMapper.writeValueAsString(request)))
                    .andExpect(status().isCreated())
                    .andExpect(jsonPath("$.name", is("Filtro de Óleo")))
                    .andExpect(jsonPath("$.active", is(true)));
        }

        @Test
        @DisplayName("deve retornar erro quando código de barras duplicado")
        void shouldReturnErrorWhenBarcodeDuplicated() throws Exception {
            ProductRequest request = ProductRequest.builder()
                    .name("Outro Produto")
                    .barcode("7891234567890")
                    .salePrice(new BigDecimal("10.00"))
                    .stockQuantity(10)
                    .build();

            mockMvc.perform(authorized(post("/products"))
                    
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(objectMapper.writeValueAsString(request)))
                    .andExpect(status().isBadRequest());
        }
    }

    @Nested
    @DisplayName("POST /products/{id}/stock")
    class AddStockMovement {

        @Test
        @DisplayName("deve registrar entrada de estoque")
        void shouldAddStockIn() throws Exception {
            StockMovementRequest request = StockMovementRequest.builder()
                    .type(MovementType.IN)
                    .quantity(20)
                    .reason("Compra fornecedor")
                    .build();

            mockMvc.perform(authorized(post("/products/" + product.getId() + "/stock"))
                    
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(objectMapper.writeValueAsString(request)))
                    .andExpect(status().isCreated())
                    .andExpect(jsonPath("$.previousQuantity", is(50)))
                    .andExpect(jsonPath("$.newQuantity", is(70)))
                    .andExpect(jsonPath("$.type", is("IN")));
        }

        @Test
        @DisplayName("deve registrar saída de estoque")
        void shouldAddStockOut() throws Exception {
            StockMovementRequest request = StockMovementRequest.builder()
                    .type(MovementType.OUT)
                    .quantity(10)
                    .reason("Venda")
                    .build();

            mockMvc.perform(authorized(post("/products/" + product.getId() + "/stock"))
                    
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(objectMapper.writeValueAsString(request)))
                    .andExpect(status().isCreated())
                    .andExpect(jsonPath("$.previousQuantity", is(50)))
                    .andExpect(jsonPath("$.newQuantity", is(40)));
        }

        @Test
        @DisplayName("deve retornar erro quando saída maior que estoque")
        void shouldReturnErrorWhenOutExceedsStock() throws Exception {
            StockMovementRequest request = StockMovementRequest.builder()
                    .type(MovementType.OUT)
                    .quantity(100)
                    .build();

            mockMvc.perform(authorized(post("/products/" + product.getId() + "/stock"))
                    
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(objectMapper.writeValueAsString(request)))
                    .andExpect(status().isBadRequest());
        }
    }

    @Nested
    @DisplayName("PATCH /products/{id}/toggle-status")
    class ToggleStatus {

        @Test
        @DisplayName("deve alternar status")
        void shouldToggleStatus() throws Exception {
            mockMvc.perform(authorized(patch("/products/" + product.getId() + "/toggle-status"))
                    )
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.active", is(false)));
        }
    }
}
