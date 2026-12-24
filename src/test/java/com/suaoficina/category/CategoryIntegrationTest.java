package com.suaoficina.category;

import com.suaoficina.IntegrationTest;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;

import static org.hamcrest.Matchers.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class CategoryIntegrationTest extends IntegrationTest {

    private Category category;

    @BeforeEach
    void setUp() {
        category = categoryRepository.save(Category.builder()
                .name("Óleo e Lubrificantes")
                .description("Óleos de motor")
                .active(true)
                .build());
    }

    @Nested
    @DisplayName("GET /categories")
    class FindAll {

        @Test
        @DisplayName("deve listar categorias")
        void shouldListCategories() throws Exception {
            mockMvc.perform(authorized(get("/categories"))
                    )
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.content", hasSize(1)))
                    .andExpect(jsonPath("$.content[0].name", is("Óleo e Lubrificantes")));
        }

        @Test
        @DisplayName("deve filtrar por status ativo")
        void shouldFilterByActiveStatus() throws Exception {
            Category inactive = Category.builder()
                    .name("Inativa")
                    .active(false)
                    .build();
            categoryRepository.save(inactive);

            mockMvc.perform(authorized(get("/categories"))
                    .param("active", "true")
                    )
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.content", hasSize(1)))
                    .andExpect(jsonPath("$.content[0].name", is("Óleo e Lubrificantes")));
        }

        @Test
        @DisplayName("deve retornar 401 sem token")
        void shouldReturn401WithoutToken() throws Exception {
            mockMvc.perform(get("/categories"))
                    .andExpect(status().isUnauthorized());
        }
    }

    @Nested
    @DisplayName("GET /categories/{id}")
    class FindById {

        @Test
        @DisplayName("deve retornar categoria por ID")
        void shouldReturnCategoryById() throws Exception {
            mockMvc.perform(authorized(get("/categories/" + category.getId()))
                    )
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.name", is("Óleo e Lubrificantes")));
        }

        @Test
        @DisplayName("deve retornar 404 quando não encontrado")
        void shouldReturn404WhenNotFound() throws Exception {
            mockMvc.perform(authorized(get("/categories/99999"))
                    )
                    .andExpect(status().isNotFound());
        }
    }

    @Nested
    @DisplayName("POST /categories")
    class Create {

        @Test
        @DisplayName("deve criar categoria")
        void shouldCreateCategory() throws Exception {
            CategoryRequest request = CategoryRequest.builder()
                    .name("Filtros")
                    .description("Filtros diversos")
                    .build();

            mockMvc.perform(authorized(post("/categories"))
                    
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(objectMapper.writeValueAsString(request)))
                    .andExpect(status().isCreated())
                    .andExpect(jsonPath("$.name", is("Filtros")))
                    .andExpect(jsonPath("$.active", is(true)));
        }

        @Test
        @DisplayName("deve retornar erro quando nome duplicado")
        void shouldReturnErrorWhenNameDuplicated() throws Exception {
            CategoryRequest request = CategoryRequest.builder()
                    .name("Óleo e Lubrificantes")
                    .build();

            mockMvc.perform(authorized(post("/categories"))
                    
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(objectMapper.writeValueAsString(request)))
                    .andExpect(status().isBadRequest());
        }
    }

    @Nested
    @DisplayName("PUT /categories/{id}")
    class Update {

        @Test
        @DisplayName("deve atualizar categoria")
        void shouldUpdateCategory() throws Exception {
            CategoryRequest request = CategoryRequest.builder()
                    .name("Óleo Atualizado")
                    .description("Descrição atualizada")
                    .build();

            mockMvc.perform(authorized(put("/categories/" + category.getId()))
                    
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(objectMapper.writeValueAsString(request)))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.name", is("Óleo Atualizado")));
        }
    }

    @Nested
    @DisplayName("PATCH /categories/{id}/toggle-status")
    class ToggleStatus {

        @Test
        @DisplayName("deve alternar status")
        void shouldToggleStatus() throws Exception {
            mockMvc.perform(authorized(patch("/categories/" + category.getId() + "/toggle-status"))
                    )
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.active", is(false)));
        }
    }
}
