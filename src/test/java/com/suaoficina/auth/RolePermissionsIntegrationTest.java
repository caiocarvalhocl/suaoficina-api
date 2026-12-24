package com.suaoficina.auth;

import com.suaoficina.IntegrationTest;
import com.suaoficina.category.Category;
import com.suaoficina.client.Client;
import com.suaoficina.payment.Payment;
import com.suaoficina.payment.PaymentMethod;
import com.suaoficina.product.Product;
import com.suaoficina.serviceorder.ServiceOrder;
import com.suaoficina.serviceorder.ServiceOrderStatus;
import com.suaoficina.user.Role;
import com.suaoficina.user.User;
import com.suaoficina.vehicle.Vehicle;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.math.BigDecimal;
import java.time.LocalDateTime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class RolePermissionsIntegrationTest extends IntegrationTest {

    private User mechanic;
    private Client client;
    private Vehicle vehicle;
    private Category category;
    private Product product;

    @BeforeEach
    void setUp() {
        mechanic = createUser("mecanico@test.com", Role.MECANICO);
        client = clientRepository.save(Client.builder().name("Cliente")
                .documentNumber("52998224725").email("cliente@test.com").phone("11999990000")
                .address("Rua A").city("Sao Paulo").state("SP").zipCode("01001000")
                .stateRegistration("ISENTO").icmsTaxpayerIndicator(com.suaoficina.fiscal.IcmsTaxpayerIndicator.ISENTO)
                .street("Rua A").number("10").district("Centro").cityCode("3550308").complement("Sala 2")
                .notes("Private client notes").build());
        vehicle = vehicleRepository.save(Vehicle.builder()
                .client(client).licensePlate("ABC1234").brand("Honda").model("CG 160")
                .notes("Vehicle notes").revisionIntervalMonths(1).build());
        category = categoryRepository.save(Category.builder().name("Óleos").build());
        product = productRepository.save(Product.builder()
                .name("Óleo 10W40")
                .category(category)
                .barcode("789")
                .costPrice(new BigDecimal("20.00"))
                .salePrice(new BigDecimal("45.00"))
                .stockQuantity(1)
                .minimumStock(5)
                .build());
    }

    @Nested
    @DisplayName("clientes")
    class Clients {

        @Test
        @DisplayName("deve restringir consultas de clientes por perfil")
        void shouldForbidMechanicFromReading() throws Exception {
            as(mechanic, get("/clients")).andExpect(status().isForbidden());
            as(mechanic, get("/clients/" + client.getId())).andExpect(status().isForbidden());
            as(mechanic, get("/clients/count")).andExpect(status().isForbidden());
        }

        @ParameterizedTest
        @EnumSource(value = Role.class, names = { "ADMIN", "OPERADOR" })
        void shouldAllowStaffToReadClients(Role role) throws Exception {
            User staff = createUser("staff@test.com", role);
            as(staff, get("/clients")).andExpect(status().isOk())
                    .andExpect(jsonPath("$.content[0].phone").value("11999990000"));
            as(staff, get("/clients/" + client.getId())).andExpect(status().isOk())
                    .andExpect(jsonPath("$.notes").value("Private client notes"));
            as(staff, get("/clients/count")).andExpect(status().isOk());
            as(staff, get("/vehicles/client/" + client.getId())).andExpect(status().isOk());
        }

        @Test
        @DisplayName("não deve permitir ao mecânico cadastrar, editar nem ativar ou desativar")
        void shouldForbidMechanicFromWriting() throws Exception {
            as(mechanic, post("/clients"), "{\"name\": \"Novo Cliente\"}").andExpect(status().isForbidden());
            as(mechanic, put("/clients/" + client.getId()), "{\"name\": \"Outro Nome\"}")
                    .andExpect(status().isForbidden());
            as(mechanic, patch("/clients/" + client.getId() + "/toggle-status")).andExpect(status().isForbidden());

            assertThat(clientRepository.findById(client.getId()).orElseThrow().getName()).isEqualTo("Cliente");
            assertThat(clientRepository.findById(client.getId()).orElseThrow().getActive()).isTrue();
        }

        @ParameterizedTest
        @EnumSource(value = Role.class, names = { "ADMIN", "OPERADOR" })
        @DisplayName("deve manter admin e operador escrevendo")
        void shouldKeepAdminAndOperatorWriting(Role role) throws Exception {
            User staff = createUser("staff@test.com", role);

            as(staff, post("/clients"), "{\"name\": \"Novo Cliente\"}").andExpect(status().isCreated());
            as(staff, put("/clients/" + client.getId()), "{\"name\": \"Outro Nome\"}").andExpect(status().isOk());
            as(staff, patch("/clients/" + client.getId() + "/toggle-status")).andExpect(status().isOk());
        }
    }

    @Nested
    @DisplayName("veículos")
    class Vehicles {

        @Test
        @DisplayName("deve permitir consultas de veiculos, exceto por cliente")
        void shouldAllowMechanicToRead() throws Exception {
            as(mechanic, get("/vehicles")).andExpect(status().isOk());
            as(mechanic, get("/vehicles/" + vehicle.getId())).andExpect(status().isOk());
            as(mechanic, get("/vehicles/license-plate/ABC-1234")).andExpect(status().isOk());
            as(mechanic, get("/vehicles/client/" + client.getId())).andExpect(status().isForbidden());
            as(mechanic, get("/vehicles/count")).andExpect(status().isOk());
            as(mechanic, get("/vehicles/revision-due")).andExpect(status().isOk());
            as(mechanic, get("/service-orders/vehicle/" + vehicle.getId())).andExpect(status().isOk());
        }

        @Test
        @DisplayName("não deve permitir ao mecânico cadastrar, editar, transferir nem ativar ou desativar")
        void shouldForbidMechanicFromWriting() throws Exception {
            Client other = clientRepository.save(Client.builder().name("Outro").build());

            as(mechanic, post("/vehicles"), vehicleJson("XYZ9876", client)).andExpect(status().isForbidden());
            as(mechanic, put("/vehicles/" + vehicle.getId()), vehicleJson("ABC1234", client))
                    .andExpect(status().isForbidden());
            as(mechanic, put("/vehicles/" + vehicle.getId()), vehicleJson("ABC1234", other))
                    .andExpect(status().isForbidden());
            as(mechanic, patch("/vehicles/" + vehicle.getId() + "/toggle-status")).andExpect(status().isForbidden());

            assertThat(vehicleRepository.count()).isEqualTo(1);
        }

        @ParameterizedTest
        @EnumSource(value = Role.class, names = { "ADMIN", "OPERADOR" })
        @DisplayName("deve manter admin e operador escrevendo")
        void shouldKeepAdminAndOperatorWriting(Role role) throws Exception {
            User staff = createUser("staff@test.com", role);

            as(staff, post("/vehicles"), vehicleJson("XYZ9876", client)).andExpect(status().isCreated());
            as(staff, put("/vehicles/" + vehicle.getId()), vehicleJson("ABC1234", client))
                    .andExpect(status().isOk());
            as(staff, patch("/vehicles/" + vehicle.getId() + "/toggle-status")).andExpect(status().isOk());
        }

        private String vehicleJson(String plate, Client owner) {
            return """
                    {"clientId": %d, "licensePlate": "%s", "brand": "Honda", "model": "CG 160"}
                    """.formatted(owner.getId(), plate);
        }
    }

    @Nested
    @DisplayName("categorias")
    class Categories {

        @Test
        @DisplayName("deve permitir ao mecânico apenas consultar")
        void shouldAllowMechanicToRead() throws Exception {
            as(mechanic, get("/categories")).andExpect(status().isOk());
            as(mechanic, get("/categories/active")).andExpect(status().isOk());
            as(mechanic, get("/categories/" + category.getId())).andExpect(status().isOk());
        }

        @Test
        @DisplayName("não deve permitir ao mecânico cadastrar, editar nem ativar ou desativar")
        void shouldForbidMechanicFromWriting() throws Exception {
            as(mechanic, post("/categories"), "{\"name\": \"Nova\"}").andExpect(status().isForbidden());
            as(mechanic, put("/categories/" + category.getId()), "{\"name\": \"Outra\"}")
                    .andExpect(status().isForbidden());
            as(mechanic, patch("/categories/" + category.getId() + "/toggle-status"))
                    .andExpect(status().isForbidden());

            assertThat(categoryRepository.findById(category.getId()).orElseThrow().getName()).isEqualTo("Óleos");
        }

        @ParameterizedTest
        @EnumSource(value = Role.class, names = { "ADMIN", "OPERADOR" })
        @DisplayName("deve manter admin e operador escrevendo")
        void shouldKeepAdminAndOperatorWriting(Role role) throws Exception {
            User staff = createUser("staff@test.com", role);

            as(staff, post("/categories"), "{\"name\": \"Nova\"}").andExpect(status().isCreated());
            as(staff, put("/categories/" + category.getId()), "{\"name\": \"Outra\"}").andExpect(status().isOk());
            as(staff, patch("/categories/" + category.getId() + "/toggle-status")).andExpect(status().isOk());
        }
    }

    @Nested
    @DisplayName("produtos e estoque")
    class Products {

        private static final String MOVEMENT = "{\"type\": \"IN\", \"quantity\": 5, \"reason\": \"Compra\"}";

        @Test
        @DisplayName("deve permitir ao mecânico consultar produtos, código de barras, estoque baixo e histórico")
        void shouldAllowMechanicToRead() throws Exception {
            as(mechanic, get("/products")).andExpect(status().isOk());
            as(mechanic, get("/products/" + product.getId())).andExpect(status().isOk());
            as(mechanic, get("/products/barcode/789")).andExpect(status().isOk());
            as(mechanic, get("/products/low-stock")).andExpect(status().isOk());
            as(mechanic, get("/products/low-stock/count")).andExpect(status().isOk());
            as(mechanic, get("/products/" + product.getId() + "/stock/history")).andExpect(status().isOk());
        }

        @Test
        @DisplayName("não deve mostrar o preço de custo ao mecânico")
        void shouldHideCostPriceFromMechanic() throws Exception {
            as(mechanic, get("/products")).andExpect(jsonPath("$.content[0].costPrice").doesNotExist())
                    .andExpect(jsonPath("$.content[0].salePrice").value(45.00));
            as(mechanic, get("/products/" + product.getId())).andExpect(jsonPath("$.costPrice").doesNotExist());
            as(mechanic, get("/products/barcode/789")).andExpect(jsonPath("$.costPrice").doesNotExist());
            as(mechanic, get("/products/low-stock")).andExpect(jsonPath("$[0].costPrice").doesNotExist());
        }

        @ParameterizedTest
        @EnumSource(value = Role.class, names = { "ADMIN", "OPERADOR" })
        @DisplayName("deve manter o preço de custo para admin e operador")
        void shouldKeepCostPriceForAdminAndOperator(Role role) throws Exception {
            User staff = createUser("staff@test.com", role);

            as(staff, get("/products/" + product.getId())).andExpect(jsonPath("$.costPrice").value(20.00));
            as(staff, get("/products")).andExpect(jsonPath("$.content[0].costPrice").value(20.00));
        }

        @Test
        @DisplayName("não deve permitir ao mecânico cadastrar, editar, ativar nem movimentar o estoque")
        void shouldForbidMechanicFromWriting() throws Exception {
            String productJson = """
                    {"name": "Outro", "salePrice": 10.00, "stockQuantity": 1}
                    """;

            as(mechanic, post("/products"), productJson).andExpect(status().isForbidden());
            as(mechanic, put("/products/" + product.getId()), productJson).andExpect(status().isForbidden());
            as(mechanic, patch("/products/" + product.getId() + "/toggle-status")).andExpect(status().isForbidden());
            as(mechanic, post("/products/" + product.getId() + "/stock"), MOVEMENT)
                    .andExpect(status().isForbidden());

            Product unchanged = productRepository.findById(product.getId()).orElseThrow();
            assertThat(unchanged.getName()).isEqualTo("Óleo 10W40");
            assertThat(unchanged.getActive()).isTrue();
            assertThat(unchanged.getStockQuantity()).isEqualTo(1);
            assertThat(productRepository.count()).isEqualTo(1);
            assertThat(stockMovementRepository.count()).isZero();
        }

        @ParameterizedTest
        @EnumSource(value = Role.class, names = { "ADMIN", "OPERADOR" })
        @DisplayName("deve manter admin e operador escrevendo e movimentando o estoque")
        void shouldKeepAdminAndOperatorWriting(Role role) throws Exception {
            User staff = createUser("staff@test.com", role);
            String productJson = """
                    {"name": "Outro", "salePrice": 10.00, "stockQuantity": 1}
                    """;

            as(staff, post("/products"), productJson).andExpect(status().isCreated());
            as(staff, put("/products/" + product.getId()), productJson).andExpect(status().isOk());
            as(staff, post("/products/" + product.getId() + "/stock"), MOVEMENT).andExpect(status().isCreated());
            as(staff, patch("/products/" + product.getId() + "/toggle-status")).andExpect(status().isOk());
        }
    }

    @ParameterizedTest
    @EnumSource(Role.class)
    void shouldApplyClientAndPaymentVisibility(Role role) throws Exception {
        User viewer = createUser("viewer@test.com", role);
        ServiceOrder order = serviceOrderRepository.save(ServiceOrder.builder()
                .client(client).vehicle(vehicle).user(admin).responsible(mechanic)
                .status(ServiceOrderStatus.COMPLETED).completedAt(LocalDateTime.now().minusMonths(3))
                .servicesAmount(new BigDecimal("100.00")).totalAmount(new BigDecimal("100.00"))
                .notes("Order notes").build());
        paymentRepository.save(Payment.builder().serviceOrder(order).user(admin)
                .method(PaymentMethod.PIX).amount(new BigDecimal("40.00"))
                .paidAt(LocalDateTime.now()).build());

        boolean isMechanic = role == Role.MECANICO;
        for (String path : new String[] { "/service-orders/" + order.getId(), "/service-orders",
                "/service-orders/vehicle/" + vehicle.getId() }) {
            String prefix = path.equals("/service-orders/" + order.getId()) ? "$" : "$.content[0]";
            ResultActions result = as(viewer, get(path)).andExpect(status().isOk())
                    .andExpect(jsonPath(prefix + ".clientId").value(client.getId()))
                    .andExpect(jsonPath(prefix + ".clientName").value("Cliente"))
                    .andExpect(jsonPath(prefix + ".notes").value("Order notes"))
                    .andExpect(jsonPath(prefix + ".totalAmount").value(100.00));
            expectNoPersonalFields(result, prefix);
            if (isMechanic) {
                result.andExpect(jsonPath(prefix + ".paymentStatus").doesNotExist())
                        .andExpect(jsonPath(prefix + ".paidAmount").doesNotExist())
                        .andExpect(jsonPath(prefix + ".remainingAmount").doesNotExist());
            } else {
                result.andExpect(jsonPath(prefix + ".paymentStatus").value("PARTIAL"))
                        .andExpect(jsonPath(prefix + ".paidAmount").value(40.00))
                        .andExpect(jsonPath(prefix + ".remainingAmount").value(60.00));
            }
        }

        for (String path : new String[] { "/vehicles", "/vehicles/" + vehicle.getId(),
                "/vehicles/license-plate/ABC1234" }) {
            String prefix = path.equals("/vehicles") ? "$.content[0]" : "$";
            ResultActions result = as(viewer, get(path)).andExpect(status().isOk())
                    .andExpect(jsonPath(prefix + ".clientId").value(client.getId()))
                    .andExpect(jsonPath(prefix + ".clientName").value("Cliente"))
                    .andExpect(jsonPath(prefix + ".notes").value("Vehicle notes"));
            expectNoPersonalFields(result, prefix);
        }

        ResultActions revisions = as(viewer, get("/vehicles/revision-due")).andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].clientId").value(client.getId()))
                .andExpect(jsonPath("$.content[0].clientName").value("Cliente"));
        ResultActions payments = as(viewer, get("/service-orders/" + order.getId() + "/payments"));
        ResultActions filtered = as(viewer, get("/service-orders").param("paymentStatus", "PARTIAL"));
        if (isMechanic) {
            expectNoPersonalFields(revisions, "$.content[0]");
            payments.andExpect(status().isForbidden()).andExpect(jsonPath("$.status").value(403));
            filtered.andExpect(status().isForbidden()).andExpect(jsonPath("$.status").value(403));
        } else {
            revisions.andExpect(jsonPath("$.content[0].clientPhone").value("11999990000"));
            payments.andExpect(status().isOk()).andExpect(jsonPath("$[0].amount").value(40.00));
            filtered.andExpect(status().isOk()).andExpect(jsonPath("$.totalElements").value(1));
        }
        as(viewer, get("/reports/revenue").param("startDate", "2000-01-01").param("endDate", "2099-12-31"))
                .andExpect(role == Role.ADMIN ? status().isOk() : status().isForbidden());
    }

    @ParameterizedTest
    @EnumSource(Role.class)
    void shouldUsePartPriceAccordingToRole(Role role) throws Exception {
        User actor = role == Role.MECANICO ? mechanic : createUser("staff@test.com", role);
        ServiceOrder order = serviceOrderRepository.save(ServiceOrder.builder()
                .client(client).vehicle(vehicle).user(admin).responsible(mechanic).build());
        String item = """
                {"type":"PART","productId":%d,"description":"Part","quantity":2,"unitPrice":0.01}
                """.formatted(product.getId());
        double expectedPrice = role == Role.MECANICO ? 45.00 : 0.01;

        as(actor, post("/service-orders/" + order.getId() + "/items"), item.replace("0.01", "0.00"))
                .andExpect(status().isBadRequest());
        as(actor, post("/service-orders/" + order.getId() + "/items"), item)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.items[0].unitPrice").value(expectedPrice))
                .andExpect(jsonPath("$.items[0].totalPrice").value(expectedPrice * 2))
                .andExpect(jsonPath("$.totalAmount").value(expectedPrice * 2));
        as(actor, get("/service-orders/" + order.getId()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items[0].unitPrice").value(expectedPrice));
    }

    @Test
    void shouldKeepMechanicPriceForUnlinkedPartsAndServices() throws Exception {
        ServiceOrder order = serviceOrderRepository.save(ServiceOrder.builder()
                .client(client).vehicle(vehicle).user(admin).responsible(mechanic).build());
        for (String type : new String[] { "PART", "SERVICE" }) {
            String item = """
                    {"type":"%s","description":"Item","quantity":1,"unitPrice":0.01}
                    """.formatted(type);
            as(mechanic, post("/service-orders/" + order.getId() + "/items"), item)
                    .andExpect(status().isCreated());
        }
        as(mechanic, get("/service-orders/" + order.getId()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items[0].unitPrice").value(0.01))
                .andExpect(jsonPath("$.items[1].unitPrice").value(0.01))
                .andExpect(jsonPath("$.totalAmount").value(0.02));
    }

    private void expectNoPersonalFields(ResultActions result, String prefix) throws Exception {
        for (String field : new String[] { "clientPhone", "clientEmail", "clientDocumentNumber",
                "clientAddress", "clientCity", "clientState", "clientZipCode", "clientNotes",
                "documentNumber", "phone", "email", "address", "city", "state", "zipCode",
                "stateRegistration", "icmsTaxpayerIndicator", "street", "number", "complement", "district", "cityCode",
                "clientStateRegistration", "clientIcmsTaxpayerIndicator", "clientStreet", "clientNumber",
                "clientComplement", "clientDistrict", "clientCityCode" }) {
            result.andExpect(jsonPath(prefix + "." + field).doesNotExist());
        }
    }

    private ResultActions as(User user, MockHttpServletRequestBuilder request) throws Exception {
        return mockMvc.perform(request.header("Authorization", bearer(user)));
    }

    private ResultActions as(User user, MockHttpServletRequestBuilder request, String body) throws Exception {
        return mockMvc.perform(request.header("Authorization", bearer(user))
                .contentType(MediaType.APPLICATION_JSON)
                .content(body));
    }
}
