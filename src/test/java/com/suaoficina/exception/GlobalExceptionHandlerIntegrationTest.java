package com.suaoficina.exception;

import com.suaoficina.IntegrationTest;
import com.suaoficina.client.Client;
import com.suaoficina.product.ProductService;
import com.suaoficina.serviceorder.ServiceOrder;
import com.suaoficina.serviceorder.ServiceOrderStatus;
import com.suaoficina.user.Role;
import com.suaoficina.user.User;
import com.suaoficina.vehicle.Vehicle;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.io.Decoders;
import io.jsonwebtoken.security.Keys;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.util.Date;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.doThrow;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@ExtendWith(OutputCaptureExtension.class)
class GlobalExceptionHandlerIntegrationTest extends IntegrationTest {

    @MockitoSpyBean
    private ProductService productService;

    @Value("${jwt.secret}")
    private String secret;

    @Nested
    @DisplayName("POST /auth/refresh")
    class RefreshToken {

        @ParameterizedTest
        @ValueSource(strings = { "abc", "invalid" })
        @DisplayName("deve retornar 401 para token inválido")
        void shouldReturn401ForInvalidRefreshToken(String refreshToken) throws Exception {
            expectError(post("/auth/refresh").header("X-Requested-With", "XMLHttpRequest").cookie(new jakarta.servlet.http.Cookie("suaoficina_refresh", refreshToken)), 401,
                    "Token de renovação inválido ou expirado")
                    .andExpect(cookie().maxAge("suaoficina_refresh", 0));
        }

        @Test
        @DisplayName("deve retornar 401 para token vencido")
        void shouldReturn401ForExpiredRefreshToken() throws Exception {
            String expired = Jwts.builder()
                    .claim("type", "refresh")
                    .subject(admin.getUsername())
                    .expiration(new Date(System.currentTimeMillis() - 1000))
                    .signWith(Keys.hmacShaKeyFor(Decoders.BASE64.decode(secret)), Jwts.SIG.HS256)
                    .compact();

            expectError(post("/auth/refresh").header("X-Requested-With", "XMLHttpRequest").cookie(new jakarta.servlet.http.Cookie("suaoficina_refresh", expired)), 401,
                    "Token de renovação inválido ou expirado")
                    .andExpect(cookie().maxAge("suaoficina_refresh", 0));
        }

        @Test
        @DisplayName("deve retornar 401 quando o usuário do token não existe")
        void shouldReturn401ForRefreshTokenOfUnknownUser() throws Exception {
            User unknown = User.builder().email("unknown@test.com").role(Role.ADMIN).build();

            expectError(post("/auth/refresh").header("X-Requested-With", "XMLHttpRequest").cookie(new jakarta.servlet.http.Cookie("suaoficina_refresh", jwtService.generateRefreshToken(unknown))), 401,
                    "Token de renovação inválido ou expirado")
                    .andExpect(cookie().maxAge("suaoficina_refresh", 0));
        }
    }

    @Nested
    @DisplayName("requisição inválida")
    class InvalidRequest {

        @Test
        @DisplayName("deve retornar 400 para JSON mal formado")
        void shouldReturn400ForMalformedJson() throws Exception {
            expectError(authorized(post("/clients"))
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("{\"name\": "), 400,
                    "Não foi possível processar a requisição. Verifique os dados enviados.");
        }

        @ParameterizedTest
        @ValueSource(strings = { "/products/abc", "/clients/abc", "/service-orders/count",
                "/service-orders/count?status=nope" })
        @DisplayName("deve retornar 400 para parâmetro ausente ou inválido")
        void shouldReturn400ForInvalidParameter(String url) throws Exception {
            expectError(authorized(get(url)), 400,
                    "Não foi possível processar a requisição. Verifique os dados enviados.");
        }

        @ParameterizedTest
        @ValueSource(strings = { "/products?sort=nope", "/products?active=true&sort=nope",
                "/products?search=a&sort=nope", "/products?search=a&active=true&sort=nope",
                "/clients?search=a&sort=nope", "/categories?search=a&sort=nope", "/vehicles?search=a&sort=nope",
                "/users?search=a&sort=nope", "/service-orders?sort=nope", "/service-orders?search=a&sort=nope",
                "/service-orders/vehicle/1?sort=nope", "/products/1/stock/history?sort=nope",
                "/products?sort=name.nope", "/products?search=a&sort=name.nope",
                "/service-orders?search=a&sort=client.nope", "/products?sort=length(name)",
                "/products?search=a&sort=length(name)" })
        @DisplayName("deve retornar 400 para campo de ordenação inválido")
        void shouldReturn400ForInvalidSort(String url) throws Exception {
            expectError(authorized(get(url)), 400, "Campo de ordenação inválido");
        }

        @Test
        @DisplayName("deve manter os erros por campo na validação")
        void shouldKeepFieldErrorsOnValidation() throws Exception {
            expectError(authorized(post("/clients"))
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("{}"), 400, "Campos inválidos")
                    .andExpect(jsonPath("$.errors.name").value("Nome é obrigatório"));
        }

        @Test
        @DisplayName("deve retornar 415 para tipo de conteúdo não suportado")
        void shouldReturn415ForUnsupportedMediaType() throws Exception {
            expectError(authorized(post("/clients")).contentType(MediaType.TEXT_PLAIN).content("abc"), 415,
                    "Envie o conteúdo da requisição em um formato suportado");
        }
    }

    @Nested
    @DisplayName("mensagens de validação em português")
    class ValidationMessages {

        @ParameterizedTest
        @CsvSource(textBlock = """
                /clients, '{}', name, Nome é obrigatório
                /clients, '{"name":"Cliente","email":"x"}', email, E-mail inválido
                /clients, '{"name":"Cliente","state":"SPP"}', state, Estado deve ter no máximo 2 caracteres
                /vehicles, '{}', clientId, Cliente é obrigatório
                /vehicles, '{}', licensePlate, Placa é obrigatória
                /vehicles, '{}', brand, Marca é obrigatória
                /vehicles, '{}', model, Modelo é obrigatório
                /vehicles, '{"licensePlate":"12"}', licensePlate, Formato de placa inválido. Use ABC-1234 ou ABC1D23
                /users, '{}', name, Nome é obrigatório
                /users, '{}', email, E-mail é obrigatório
                /users, '{"name":"Ana","email":"x"}', email, E-mail inválido
                """)
        @DisplayName("deve validar cliente, veículo e usuário em português")
        void shouldValidateInPortuguese(String url, String body, String field, String message) throws Exception {
            expectError(authorized(post(url)).contentType(MediaType.APPLICATION_JSON).content(body), 400,
                    "Campos inválidos")
                    .andExpect(jsonPath("$.errors." + field).value(message));
        }

        @ParameterizedTest
        @CsvSource(textBlock = """
                '{}', email, E-mail é obrigatório
                '{}', password, Senha é obrigatória
                '{"email":"x","password":"secret123"}', email, E-mail inválido
                """)
        @DisplayName("deve validar o login em português")
        void shouldValidateLoginInPortuguese(String body, String field, String message) throws Exception {
            expectError(post("/auth/login").contentType(MediaType.APPLICATION_JSON).content(body), 400,
                    "Campos inválidos")
                    .andExpect(jsonPath("$.errors." + field).value(message));
        }
    }

    @Nested
    @DisplayName("troca de senha")
    class Password {

        @ParameterizedTest
        @CsvSource(textBlock = """
                '{"newPassword":"novaSenha123"}', currentPassword, A senha atual é obrigatória
                '{"currentPassword":"secret123"}', newPassword, A nova senha é obrigatória
                '{"currentPassword":"secret123","newPassword":"12345"}', newPassword, A nova senha deve ter entre 10 e 72 caracteres
                """)
        @DisplayName("deve validar a troca da própria senha")
        void shouldValidateMyPassword(String body, String field, String message) throws Exception {
            expectError(patchJson("/users/me/password", body), 400, "Campos inválidos")
                    .andExpect(jsonPath("$.errors." + field).value(message));
        }

        @ParameterizedTest
        @CsvSource({
                "{}, A nova senha é obrigatória",
                "{\"password\":\"12345\"}, A nova senha deve ter entre 10 e 72 caracteres"
        })
        @DisplayName("deve validar a troca de senha feita pelo admin")
        void shouldValidateAdminPasswordChange(String body, String message) throws Exception {
            expectError(patchJson("/users/" + admin.getId() + "/password", body), 400, "Campos inválidos")
                    .andExpect(jsonPath("$.errors.password").value(message));
        }

        @Test
        @DisplayName("deve alterar a própria senha")
        void shouldChangeMyPassword() throws Exception {
            mockMvc.perform(patchJson("/users/me/password",
                    "{\"currentPassword\":\"secret123\",\"newPassword\":\"novaSenha123\"}"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.token").isNotEmpty());

            assertThat(passwordEncoder.matches("novaSenha123",
                    userRepository.findById(admin.getId()).orElseThrow().getPasswordHash())).isTrue();
        }

        @Test
        @DisplayName("deve permitir que o admin altere a senha")
        void shouldChangePasswordAsAdmin() throws Exception {
            mockMvc.perform(patchJson("/users/" + admin.getId() + "/password", "{\"password\":\"novaSenha123\"}"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.message").value("Senha alterada com sucesso"));

            assertThat(passwordEncoder.matches("novaSenha123",
                    userRepository.findById(admin.getId()).orElseThrow().getPasswordHash())).isTrue();
        }
    }

    @Nested
    @DisplayName("status da OS")
    class ServiceOrderStatusChange {

        @Test
        @DisplayName("deve exigir o status da OS")
        void shouldRequireServiceOrderStatus() throws Exception {
            expectError(patchJson("/service-orders/1/status", "{}"), 400, "Campos inválidos")
                    .andExpect(jsonPath("$.errors.status").value("Campo 'status' é obrigatório"));
        }

        @Test
        @DisplayName("deve listar os status aceitos")
        void shouldListAcceptedServiceOrderStatuses() throws Exception {
            expectError(patchJson("/service-orders/1/status", "{\"status\":\"invalido\"}"), 400,
                    "Status inválido: 'invalido'. Valores aceitos: [QUOTE, OPEN, IN_PROGRESS, WAITING_PARTS, COMPLETED, CANCELLED, REJECTED]");
        }

        @Test
        @DisplayName("deve aceitar o status em minúsculas")
        void shouldAcceptLowercaseServiceOrderStatus() throws Exception {
            Client client = clientRepository.save(Client.builder().name("Cliente").build());
            Vehicle vehicle = vehicleRepository.save(Vehicle.builder()
                    .client(client).brand("Honda").model("CG").licensePlate("ABC1234").build());
            ServiceOrder order = serviceOrderRepository.save(ServiceOrder.builder()
                    .client(client).vehicle(vehicle).user(admin).status(ServiceOrderStatus.OPEN).build());

            mockMvc.perform(patchJson("/service-orders/" + order.getId() + "/status",
                    "{\"status\":\"in_progress\"}"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.status").value("IN_PROGRESS"));

            assertThat(serviceOrderRepository.findById(order.getId()).orElseThrow().getStatus())
                    .isEqualTo(ServiceOrderStatus.IN_PROGRESS);
        }
    }

    @Nested
    @DisplayName("recurso, rota, método e erro inesperado")
    class Errors {

        @Test
        @DisplayName("deve retornar 404 para registro inexistente")
        void shouldTranslateMissingResource() throws Exception {
            long id = Long.MAX_VALUE;
            expectError(authorized(get("/clients/" + id)), 404, "Cliente não encontrado com id: " + id);
        }

        @Test
        @DisplayName("deve retornar 404 para rota inexistente")
        void shouldReturn404ForUnknownRoute() throws Exception {
            expectError(authorized(get("/nope")), 404, "Rota não encontrada");
        }

        @ParameterizedTest
        @ValueSource(strings = { "/products", "/service-orders/1", "/clients/1" })
        @DisplayName("deve retornar 405 para método não suportado")
        void shouldReturn405ForUnsupportedMethod(String url) throws Exception {
            expectError(authorized(delete(url)), 405, "Método HTTP não suportado para esta rota")
                    .andExpect(header().exists("Allow"));
        }

        @Test
        @DisplayName("deve retornar 500 e registrar no log um erro inesperado")
        void shouldReturn500AndLogUnexpectedError(CapturedOutput output) throws Exception {
            doThrow(new IllegalStateException("detalhe interno")).when(productService).findLowStock();

            expectError(authorized(get("/products/low-stock")), 500,
                    "Ocorreu um erro inesperado. Tente novamente mais tarde.");

            assertThat(output).contains("java.lang.IllegalStateException: detalhe interno", "\tat ");
        }
    }

    private MockHttpServletRequestBuilder patchJson(String url, String body) {
        return authorized(patch(url)).contentType(MediaType.APPLICATION_JSON).content(body);
    }

    private ResultActions expectError(MockHttpServletRequestBuilder request, int status, String message)
            throws Exception {
        return mockMvc.perform(request)
                .andExpect(status().is(status))
                .andExpect(jsonPath("$.timestamp").isNotEmpty())
                .andExpect(jsonPath("$.status").value(status))
                .andExpect(jsonPath("$.error").isNotEmpty())
                .andExpect(jsonPath("$.message").value(message));
    }
}
