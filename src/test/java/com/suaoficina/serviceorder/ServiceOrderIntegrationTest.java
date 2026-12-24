package com.suaoficina.serviceorder;

import com.suaoficina.IntegrationTest;
import com.suaoficina.client.Client;
import com.suaoficina.product.Product;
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

import java.math.BigDecimal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class ServiceOrderIntegrationTest extends IntegrationTest {

    private Client client;
    private Vehicle vehicle;

    @BeforeEach
    void setUp() {
        client = clientRepository.save(Client.builder().name("Cliente").build());
        vehicle = vehicleRepository.save(Vehicle.builder()
                .client(client)
                .licensePlate("ABC1234")
                .brand("Honda")
                .model("CG 160")
                .build());
    }

    @Nested
    @DisplayName("PATCH /service-orders/{id}/status")
    class ChangeStatus {

        @Test
        @DisplayName("não deve concluir uma OS sem itens e deve mantê-la em andamento")
        void shouldRejectCompletingOrderWithoutItems() throws Exception {
            Long orderId = saveOrder(ServiceOrderStatus.IN_PROGRESS);

            changeStatus(orderId, "COMPLETED")
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.message").value("Não é possível concluir uma OS sem itens"));

            assertThat(serviceOrderRepository.findById(orderId).orElseThrow().getStatus())
                    .isEqualTo(ServiceOrderStatus.IN_PROGRESS);
        }

        @Test
        @DisplayName("deve concluir uma OS com pelo menos um item")
        void shouldCompleteOrderWithItems() throws Exception {
            Long orderId = saveOrder(ServiceOrderStatus.IN_PROGRESS);
            addServiceItem(orderId);

            changeStatus(orderId, "COMPLETED")
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.status").value("COMPLETED"))
                    .andExpect(jsonPath("$.completedAt").isNotEmpty());
        }

        @Test
        @DisplayName("deve voltar a recusar a conclusão quando o único item é removido")
        void shouldRejectCompletingOrderAfterRemovingLastItem() throws Exception {
            Long orderId = saveOrder(ServiceOrderStatus.IN_PROGRESS);
            Long itemId = addServiceItem(orderId);
            mockMvc.perform(authorized(delete("/service-orders/" + orderId + "/items/" + itemId)))
                    .andExpect(status().isOk());

            changeStatus(orderId, "COMPLETED").andExpect(status().isBadRequest());
        }

        @Test
        @DisplayName("deve permitir cancelar uma OS sem itens")
        void shouldCancelOrderWithoutItems() throws Exception {
            Long orderId = saveOrder(ServiceOrderStatus.IN_PROGRESS);

            changeStatus(orderId, "CANCELLED")
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.status").value("CANCELLED"));
        }
    }

    @Nested
    @DisplayName("POST /service-orders")
    class Create {

        @Test
        @DisplayName("deve abrir a OS com o mecânico responsável e expor id e nome na resposta")
        void shouldCreateOrderWithResponsible() throws Exception {
            User mechanic = createMechanic("mecanico@test.com");

            createOrder(mechanic.getId().toString())
                    .andExpect(status().isCreated())
                    .andExpect(jsonPath("$.responsibleId").value(mechanic.getId()))
                    .andExpect(jsonPath("$.responsibleName").value("mecanico@test.com"))
                    .andExpect(jsonPath("$.userId").value(admin.getId()));
        }

        @Test
        @DisplayName("deve abrir a OS sem responsável")
        void shouldCreateOrderWithoutResponsible() throws Exception {
            createOrder("null")
                    .andExpect(status().isCreated())
                    .andExpect(jsonPath("$.responsibleId").doesNotExist())
                    .andExpect(jsonPath("$.responsibleName").doesNotExist());
        }

        @Test
        @DisplayName("não deve abrir a OS com um mecânico inativo como responsável")
        void shouldRejectInactiveResponsible() throws Exception {
            User mechanic = createMechanic("inativo@test.com");
            mechanic.setActive(false);
            userRepository.save(mechanic);

            createOrder(mechanic.getId().toString())
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.message")
                            .value("Não é possível indicar um mecânico inativo como responsável"));

            assertThat(serviceOrderRepository.count()).isZero();
        }

        @ParameterizedTest
        @EnumSource(value = Role.class, names = { "ADMIN", "OPERADOR" })
        @DisplayName("não deve abrir a OS com um responsável que não é mecânico")
        void shouldRejectResponsibleWithoutMechanicRole(Role role) throws Exception {
            User user = createUser("outro@test.com", role);

            createOrder(user.getId().toString())
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.message").value("O responsável deve ser um usuário com perfil de mecânico"));

            assertThat(serviceOrderRepository.count()).isZero();
        }

        @Test
        @DisplayName("deve responder 404 quando o responsável não existe")
        void shouldReturnNotFoundForUnknownResponsible() throws Exception {
            createOrder("99999").andExpect(status().isNotFound());
        }

        @ParameterizedTest
        @EnumSource(value = Role.class, names = { "ADMIN", "OPERADOR" })
        @DisplayName("deve permitir que admin e operador abram a OS e indiquem o responsável")
        void shouldAllowAdminAndOperatorToOpenOrder(Role role) throws Exception {
            User opener = createUser("abre@test.com", role);
            User mechanic = createMechanic("mecanico@test.com");

            mockMvc.perform(post("/service-orders").header("Authorization", bearer(opener))
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(orderBody(mechanic.getId().toString())))
                    .andExpect(status().isCreated())
                    .andExpect(jsonPath("$.userId").value(opener.getId()))
                    .andExpect(jsonPath("$.responsibleId").value(mechanic.getId()));
        }

        @Test
        @DisplayName("não deve permitir que um mecânico abra a OS, nem para si mesmo")
        void shouldForbidMechanicFromOpeningOrder() throws Exception {
            User mechanic = createMechanic("mecanico@test.com");

            mockMvc.perform(post("/service-orders").header("Authorization", bearer(mechanic))
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(orderBody(mechanic.getId().toString())))
                    .andExpect(status().isForbidden());

            assertThat(serviceOrderRepository.count()).isZero();
        }
    }

    @Nested
    @DisplayName("PUT /service-orders/{id}")
    class Update {

        @ParameterizedTest
        @EnumSource(value = ServiceOrderStatus.class, names = { "OPEN", "IN_PROGRESS" })
        @DisplayName("deve trocar o responsável enquanto a OS está aberta ou em andamento")
        void shouldChangeResponsibleWhileEditable(ServiceOrderStatus status) throws Exception {
            User first = createMechanic("primeiro@test.com");
            User second = createMechanic("segundo@test.com");
            Long orderId = saveOrderWithResponsible(status, first);

            updateOrder(orderId, second.getId().toString())
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.responsibleId").value(second.getId()))
                    .andExpect(jsonPath("$.responsibleName").value("segundo@test.com"));

            assertThat(responsibleIdOf(orderId)).isEqualTo(second.getId());
        }

        @Test
        @DisplayName("deve limpar o responsável quando o campo vem vazio")
        void shouldClearResponsible() throws Exception {
            Long orderId = saveOrderWithResponsible(ServiceOrderStatus.OPEN, createMechanic("mecanico@test.com"));

            updateOrder(orderId, "null")
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.responsibleId").doesNotExist());

            assertThat(responsibleIdOf(orderId)).isNull();
        }

        @ParameterizedTest
        @EnumSource(value = ServiceOrderStatus.class, names = { "WAITING_PARTS", "COMPLETED", "CANCELLED" })
        @DisplayName("não deve trocar o responsável de uma OS que não pode ser editada")
        void shouldNotChangeResponsibleWhenLocked(ServiceOrderStatus status) throws Exception {
            User first = createMechanic("primeiro@test.com");
            User second = createMechanic("segundo@test.com");
            Long orderId = saveOrderWithResponsible(status, first);

            updateOrder(orderId, second.getId().toString()).andExpect(status().isBadRequest());

            assertThat(responsibleIdOf(orderId)).isEqualTo(first.getId());
        }

        @Test
        @DisplayName("deve manter o responsável que foi desativado depois ao editar a OS")
        void shouldKeepResponsibleDeactivatedLater() throws Exception {
            User mechanic = createMechanic("mecanico@test.com");
            Long orderId = saveOrderWithResponsible(ServiceOrderStatus.IN_PROGRESS, mechanic);
            mechanic.setActive(false);
            userRepository.save(mechanic);

            updateOrder(orderId, mechanic.getId().toString())
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.responsibleId").value(mechanic.getId()));
        }

        @Test
        @DisplayName("não deve trocar o responsável por um mecânico inativo")
        void shouldRejectChangingToInactiveMechanic() throws Exception {
            User first = createMechanic("primeiro@test.com");
            User inactive = createMechanic("inativo@test.com");
            inactive.setActive(false);
            userRepository.save(inactive);
            Long orderId = saveOrderWithResponsible(ServiceOrderStatus.OPEN, first);

            updateOrder(orderId, inactive.getId().toString())
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.message")
                            .value("Não é possível indicar um mecânico inativo como responsável"));

            assertThat(responsibleIdOf(orderId)).isEqualTo(first.getId());
        }

        @Test
        @DisplayName("não deve trocar o responsável por um usuário que não é mecânico")
        void shouldRejectChangingToNonMechanic() throws Exception {
            User first = createMechanic("primeiro@test.com");
            User operator = createUser("operador@test.com", Role.OPERADOR);
            Long orderId = saveOrderWithResponsible(ServiceOrderStatus.OPEN, first);

            updateOrder(orderId, operator.getId().toString())
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.message").value("O responsável deve ser um usuário com perfil de mecânico"));

            assertThat(responsibleIdOf(orderId)).isEqualTo(first.getId());
        }
    }

    @Nested
    @DisplayName("GET /service-orders")
    class FindAll {

        @Test
        @DisplayName("deve filtrar as ordens pelo responsável")
        void shouldFilterByResponsible() throws Exception {
            User first = createMechanic("primeiro@test.com");
            User second = createMechanic("segundo@test.com");
            Long firstOrder = saveOrderWithResponsible(ServiceOrderStatus.OPEN, first);
            saveOrderWithResponsible(ServiceOrderStatus.OPEN, second);
            saveOrder(ServiceOrderStatus.OPEN);

            mockMvc.perform(authorized(get("/service-orders")).param("responsibleId", first.getId().toString()))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.totalElements").value(1))
                    .andExpect(jsonPath("$.content[0].id").value(firstOrder))
                    .andExpect(jsonPath("$.content[0].responsibleName").value("primeiro@test.com"));
        }

        @Test
        @DisplayName("deve combinar o filtro de responsável com o de status e o de busca")
        void shouldCombineResponsibleWithOtherFilters() throws Exception {
            User mechanic = createMechanic("mecanico@test.com");
            saveOrderWithResponsible(ServiceOrderStatus.OPEN, mechanic);
            Long inProgress = saveOrderWithResponsible(ServiceOrderStatus.IN_PROGRESS, mechanic);

            mockMvc.perform(authorized(get("/service-orders"))
                    .param("responsibleId", mechanic.getId().toString())
                    .param("status", "IN_PROGRESS")
                    .param("search", "abc"))
                    .andExpect(jsonPath("$.totalElements").value(1))
                    .andExpect(jsonPath("$.content[0].id").value(inProgress));
        }

        @Test
        @DisplayName("deve listar todas as ordens sem o filtro de responsável")
        void shouldListEveryOrderWithoutResponsibleFilter() throws Exception {
            saveOrderWithResponsible(ServiceOrderStatus.OPEN, createMechanic("mecanico@test.com"));
            saveOrder(ServiceOrderStatus.OPEN);

            mockMvc.perform(authorized(get("/service-orders")))
                    .andExpect(jsonPath("$.totalElements").value(2));
        }

        @Test
        @DisplayName("deve devolver o responsável também na consulta por id")
        void shouldExposeResponsibleOnFindById() throws Exception {
            User mechanic = createMechanic("mecanico@test.com");
            Long orderId = saveOrderWithResponsible(ServiceOrderStatus.OPEN, mechanic);

            mockMvc.perform(authorized(get("/service-orders/" + orderId)))
                    .andExpect(jsonPath("$.responsibleId").value(mechanic.getId()))
                    .andExpect(jsonPath("$.responsibleName").value("mecanico@test.com"));
        }
    }

    @Nested
    @DisplayName("acesso do mecânico às OS")
    class MechanicAccess {

        private User mechanic;
        private User otherMechanic;

        @BeforeEach
        void setUpMechanics() {
            mechanic = createMechanic("mecanico@test.com");
            otherMechanic = createMechanic("outro@test.com");
        }

        @Test
        @DisplayName("deve listar e consultar todas as OS, também as de outros e as sem responsável")
        void shouldReadEveryOrder() throws Exception {
            Long own = saveOrderWithResponsible(ServiceOrderStatus.OPEN, mechanic);
            Long other = saveOrderWithResponsible(ServiceOrderStatus.OPEN, otherMechanic);
            Long unassigned = saveOrder(ServiceOrderStatus.OPEN);

            mockMvc.perform(get("/service-orders").header("Authorization", bearer(mechanic)))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.totalElements").value(3));
            for (Long id : new Long[] { own, other, unassigned }) {
                mockMvc.perform(get("/service-orders/" + id).header("Authorization", bearer(mechanic)))
                        .andExpect(status().isOk());
            }
            mockMvc.perform(get("/service-orders/vehicle/" + vehicle.getId())
                    .header("Authorization", bearer(mechanic)))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.totalElements").value(3));
            mockMvc.perform(get("/service-orders/count").param("status", "OPEN")
                    .header("Authorization", bearer(mechanic)))
                    .andExpect(status().isOk());
        }

        @Test
        @DisplayName("deve adicionar e remover itens da OS em que é o responsável")
        void shouldAddAndRemoveItemsOfOwnOrder() throws Exception {
            Long orderId = saveOrderWithResponsible(ServiceOrderStatus.IN_PROGRESS, mechanic);

            String body = addItemAs(mechanic, orderId)
                    .andExpect(status().isCreated())
                    .andExpect(jsonPath("$.items.length()").value(1))
                    .andReturn().getResponse().getContentAsString();
            long itemId = objectMapper.readTree(body).at("/items/0/id").asLong();

            mockMvc.perform(delete("/service-orders/" + orderId + "/items/" + itemId)
                    .header("Authorization", bearer(mechanic)))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.items.length()").value(0));
        }

        @Test
        @DisplayName("deve mudar o status da OS em que é o responsável")
        void shouldChangeStatusOfOwnOrder() throws Exception {
            Long orderId = saveOrderWithResponsible(ServiceOrderStatus.OPEN, mechanic);

            changeStatusAs(mechanic, orderId, "IN_PROGRESS")
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.status").value("IN_PROGRESS"));
            addItemAs(mechanic, orderId).andExpect(status().isCreated());
            changeStatusAs(mechanic, orderId, "COMPLETED")
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.status").value("COMPLETED"));
        }

        @Test
        @DisplayName("deve seguir a tabela de transições e a regra de edição também na OS própria")
        void shouldKeepTransitionAndEditabilityRulesOnOwnOrder() throws Exception {
            Long openOrder = saveOrderWithResponsible(ServiceOrderStatus.OPEN, mechanic);
            Long waitingOrder = saveOrderWithResponsible(ServiceOrderStatus.WAITING_PARTS, mechanic);

            changeStatusAs(mechanic, openOrder, "COMPLETED").andExpect(status().isBadRequest());
            addItemAs(mechanic, waitingOrder).andExpect(status().isBadRequest());
        }

        @Test
        @DisplayName("deve baixar o estoque ao adicionar uma peça na OS própria")
        void shouldDeductStockWhenAddingPartToOwnOrder() throws Exception {
            Product product = productRepository.save(Product.builder()
                    .name("Óleo").salePrice(BigDecimal.TEN).stockQuantity(10).build());
            Long orderId = saveOrderWithResponsible(ServiceOrderStatus.IN_PROGRESS, mechanic);

            mockMvc.perform(post("/service-orders/" + orderId + "/items")
                    .header("Authorization", bearer(mechanic))
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("""
                            {"type": "PART", "productId": %d, "description": "Óleo", "quantity": 3, "unitPrice": 10.00}
                            """.formatted(product.getId())))
                    .andExpect(status().isCreated());

            assertThat(productRepository.findById(product.getId()).orElseThrow().getStockQuantity()).isEqualTo(7);
        }

        @Test
        @DisplayName("não deve alterar OS de outro responsável")
        void shouldForbidChangingOrderOfAnotherMechanic() throws Exception {
            Long orderId = saveOrderWithResponsible(ServiceOrderStatus.IN_PROGRESS, otherMechanic);
            Long itemId = addServiceItem(orderId);

            addItemAs(mechanic, orderId).andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.message").value("Apenas o mecânico responsável pode alterar esta OS"));
            mockMvc.perform(delete("/service-orders/" + orderId + "/items/" + itemId)
                    .header("Authorization", bearer(mechanic)))
                    .andExpect(status().isForbidden());
            changeStatusAs(mechanic, orderId, "CANCELLED").andExpect(status().isForbidden());

            assertThat(serviceOrderRepository.findById(orderId).orElseThrow().getStatus())
                    .isEqualTo(ServiceOrderStatus.IN_PROGRESS);
        }

        @Test
        @DisplayName("não deve alterar OS sem responsável")
        void shouldForbidChangingUnassignedOrder() throws Exception {
            Long orderId = saveOrder(ServiceOrderStatus.IN_PROGRESS);
            Long itemId = addServiceItem(orderId);

            addItemAs(mechanic, orderId).andExpect(status().isForbidden());
            mockMvc.perform(delete("/service-orders/" + orderId + "/items/" + itemId)
                    .header("Authorization", bearer(mechanic)))
                    .andExpect(status().isForbidden());
            changeStatusAs(mechanic, orderId, "COMPLETED").andExpect(status().isForbidden());
        }

        @Test
        @DisplayName("não deve editar os dados da OS, nem a própria")
        void shouldForbidUpdatingOrderData() throws Exception {
            Long orderId = saveOrderWithResponsible(ServiceOrderStatus.OPEN, mechanic);

            mockMvc.perform(put("/service-orders/" + orderId).header("Authorization", bearer(mechanic))
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("{\"clientId\":" + client.getId() + ",\"vehicleId\":" + vehicle.getId()
                            + ",\"responsibleId\":" + mechanic.getId() + ",\"notes\":\"alterada\"}"))
                    .andExpect(status().isForbidden());
        }

        @Test
        @DisplayName("deve editar apenas o defeito relatado e o nível de combustível")
        void shouldUpdateOnlyChecklistFields() throws Exception {
            Long orderId = saveOrderWithResponsible(ServiceOrderStatus.OPEN, mechanic);

            mockMvc.perform(put("/service-orders/" + orderId).header("Authorization", bearer(mechanic))
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("{\"clientId\":" + client.getId() + ",\"vehicleId\":" + vehicle.getId()
                            + ",\"responsibleId\":" + mechanic.getId()
                            + ",\"reportedProblem\":\"Barulho na corrente\",\"fuelLevel\":\"HALF\"}"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.reportedProblem").value("Barulho na corrente"))
                    .andExpect(jsonPath("$.fuelLevel").value("HALF"));
        }

        @Test
        @DisplayName("não deve indicar, trocar nem limpar o responsável")
        void shouldForbidChangingResponsible() throws Exception {
            Long orderId = saveOrderWithResponsible(ServiceOrderStatus.OPEN, mechanic);

            for (String responsibleId : new String[] { otherMechanic.getId().toString(), "null" }) {
                mockMvc.perform(put("/service-orders/" + orderId).header("Authorization", bearer(mechanic))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(orderBody(responsibleId)))
                        .andExpect(status().isForbidden());
            }
            assertThat(responsibleIdOf(orderId)).isEqualTo(mechanic.getId());
        }

        @ParameterizedTest
        @EnumSource(value = Role.class, names = { "ADMIN", "OPERADOR" })
        @DisplayName("deve manter admin e operador alterando qualquer OS, com ou sem responsável")
        void shouldKeepAdminAndOperatorChangingAnyOrder(Role role) throws Exception {
            User staff = createUser("staff@test.com", role);
            Long assigned = saveOrderWithResponsible(ServiceOrderStatus.IN_PROGRESS, mechanic);
            Long unassigned = saveOrder(ServiceOrderStatus.IN_PROGRESS);

            for (Long orderId : new Long[] { assigned, unassigned }) {
                addItemAs(staff, orderId).andExpect(status().isCreated());
                changeStatusAs(staff, orderId, "CANCELLED").andExpect(status().isOk());
            }
        }

        private ResultActions addItemAs(User user, Long orderId) throws Exception {
            return mockMvc.perform(post("/service-orders/" + orderId + "/items")
                    .header("Authorization", bearer(user))
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("""
                            {"type": "SERVICE", "description": "Troca de óleo", "quantity": 1, "unitPrice": 80.00}
                            """));
        }

        private ResultActions changeStatusAs(User user, Long orderId, String targetStatus) throws Exception {
            return mockMvc.perform(patch("/service-orders/" + orderId + "/status")
                    .header("Authorization", bearer(user))
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("{\"status\":\"" + targetStatus + "\"}"));
        }
    }

    private User createMechanic(String email) {
        return createUser(email, Role.MECANICO);
    }

    private Long saveOrderWithResponsible(ServiceOrderStatus status, User responsible) {
        return serviceOrderRepository.save(ServiceOrder.builder()
                .client(client)
                .vehicle(vehicle)
                .user(admin)
                .responsible(responsible)
                .status(status)
                .build()).getId();
    }

    private Long responsibleIdOf(Long orderId) throws Exception {
        String body = mockMvc.perform(authorized(get("/service-orders/" + orderId)))
                .andReturn().getResponse().getContentAsString();
        var responsibleId = objectMapper.readTree(body).get("responsibleId");
        return responsibleId == null || responsibleId.isNull() ? null : responsibleId.asLong();
    }

    private String orderBody(String responsibleId) {
        return "{\"clientId\":" + client.getId() + ",\"vehicleId\":" + vehicle.getId()
                + ",\"responsibleId\":" + responsibleId + "}";
    }

    @Test
    void shouldRejectDiscountOnEmptyOrderOnCreateAndUpdate() throws Exception {
        String body = "{\"clientId\":" + client.getId() + ",\"vehicleId\":" + vehicle.getId()
                + ",\"discountAmount\":10}";
        mockMvc.perform(authorized(post("/service-orders")).contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Desconto (R$ 10) não pode ser maior que o subtotal da OS (R$ 0)"));
        Long id = saveOrder(ServiceOrderStatus.QUOTE);
        mockMvc.perform(authorized(put("/service-orders/" + id)).contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Desconto (R$ 10) não pode ser maior que o subtotal da OS (R$ 0)"));
    }

    private ResultActions createOrder(String responsibleId) throws Exception {
        return mockMvc.perform(authorized(post("/service-orders"))
                .contentType(MediaType.APPLICATION_JSON)
                .content(orderBody(responsibleId)));
    }

    private ResultActions updateOrder(Long orderId, String responsibleId) throws Exception {
        return mockMvc.perform(authorized(put("/service-orders/" + orderId))
                .contentType(MediaType.APPLICATION_JSON)
                .content(orderBody(responsibleId)));
    }

    private Long saveOrder(ServiceOrderStatus status) {
        return serviceOrderRepository.save(ServiceOrder.builder()
                .client(client)
                .vehicle(vehicle)
                .user(admin)
                .status(status)
                .build()).getId();
    }

    private Long addServiceItem(Long orderId) throws Exception {
        ServiceOrderItemRequest item = ServiceOrderItemRequest.builder()
                .type(ServiceOrderItemType.SERVICE)
                .description("Troca de óleo")
                .quantity(1)
                .unitPrice(new BigDecimal("80.00"))
                .build();
        String body = mockMvc.perform(authorized(post("/service-orders/" + orderId + "/items"))
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(item)))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        return objectMapper.readTree(body).at("/items/0/id").asLong();
    }

    private ResultActions changeStatus(Long orderId, String targetStatus) throws Exception {
        return mockMvc.perform(authorized(patch("/service-orders/" + orderId + "/status"))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"status\":\"" + targetStatus + "\"}"));
    }
}
