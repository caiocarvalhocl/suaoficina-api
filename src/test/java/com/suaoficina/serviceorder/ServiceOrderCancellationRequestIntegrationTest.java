package com.suaoficina.serviceorder;

import com.suaoficina.IntegrationTest;
import com.suaoficina.client.Client;
import com.suaoficina.product.Product;
import com.suaoficina.product.StockMovement;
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
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class ServiceOrderCancellationRequestIntegrationTest extends IntegrationTest {

    private Client client;
    private Vehicle vehicle;
    private Product oil;
    private User operator;
    private User mechanic;
    private User otherMechanic;

    @BeforeEach
    void setUp() {
        operator = createUser("operator@test.com", Role.OPERADOR);
        mechanic = createUser("mechanic@test.com", Role.MECANICO);
        otherMechanic = createUser("other@test.com", Role.MECANICO);
        client = clientRepository.save(Client.builder().name("Cliente").build());
        vehicle = vehicleRepository.save(Vehicle.builder()
                .client(client)
                .licensePlate("ABC1234")
                .brand("Honda")
                .model("CG 160")
                .build());
        oil = productRepository.save(Product.builder()
                .name("Óleo 10W40")
                .costPrice(new BigDecimal("20.00"))
                .salePrice(new BigDecimal("45.00"))
                .stockQuantity(10)
                .build());
    }

    @Nested
    @DisplayName("PATCH /service-orders/{id}/status")
    class DirectCancellation {

        @ParameterizedTest
        @EnumSource(value = ServiceOrderStatus.class, names = { "QUOTE", "OPEN", "IN_PROGRESS", "WAITING_PARTS" })
        @DisplayName("não deve deixar o mecânico responsável cancelar diretamente")
        void shouldForbidResponsibleMechanicToCancelDirectly(ServiceOrderStatus status) throws Exception {
            Long orderId = saveOrder(status, mechanic);

            changeStatus(orderId, "CANCELLED", mechanic)
                    .andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.message").value(
                            "O mecânico não pode cancelar a OS diretamente; solicite o cancelamento informando o motivo"));

            assertThat(statusOf(orderId)).isEqualTo(status);
        }

        @ParameterizedTest
        @EnumSource(value = Role.class, names = { "ADMIN", "OPERADOR" })
        @DisplayName("deve manter o cancelamento direto para admin e operador")
        void shouldKeepDirectCancellationForStaff(Role role) throws Exception {
            User staff = createUser("staff@test.com", role);
            Long orderId = saveOrder(ServiceOrderStatus.IN_PROGRESS, mechanic);

            changeStatus(orderId, "CANCELLED", staff)
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.status").value("CANCELLED"));
        }
    }

    @Nested
    @DisplayName("POST /service-orders/{id}/cancellation-requests")
    class Request {

        @Test
        @DisplayName("deve registrar a solicitação do mecânico responsável e mostrá-la na OS")
        void shouldRecordRequestOfResponsibleMechanic() throws Exception {
            Long orderId = saveOrder(ServiceOrderStatus.IN_PROGRESS, mechanic);

            requestCancellation(orderId, mechanic, "  Cliente desistiu do serviço  ")
                    .andExpect(status().isCreated())
                    .andExpect(jsonPath("$.status").value("IN_PROGRESS"))
                    .andExpect(jsonPath("$.cancellationRequestPending").value(true))
                    .andExpect(jsonPath("$.cancellationRequestReason").value("Cliente desistiu do serviço"))
                    .andExpect(jsonPath("$.cancellationRequestedByUserName").value("mechanic@test.com"))
                    .andExpect(jsonPath("$.cancellationRequestedAt").isNotEmpty());

            history(orderId, admin)
                    .andExpect(jsonPath("$", hasSize(1)))
                    .andExpect(jsonPath("$[0].status").value("PENDING"))
                    .andExpect(jsonPath("$[0].reason").value("Cliente desistiu do serviço"))
                    .andExpect(jsonPath("$[0].requestedByUserId").value(mechanic.getId()))
                    .andExpect(jsonPath("$[0].decidedByUserId").value(nullValue()))
                    .andExpect(jsonPath("$[0].decidedAt").value(nullValue()));
        }

        @ParameterizedTest
        @EnumSource(value = Role.class, names = { "ADMIN", "OPERADOR" })
        @DisplayName("deve aceitar a solicitação de admin e operador, com ou sem responsável")
        void shouldAcceptRequestOfStaff(Role role) throws Exception {
            User staff = createUser("staff@test.com", role);
            Long assigned = saveOrder(ServiceOrderStatus.OPEN, mechanic);
            Long unassigned = saveOrder(ServiceOrderStatus.OPEN, null);

            requestCancellation(assigned, staff, "Motivo").andExpect(status().isCreated());
            requestCancellation(unassigned, staff, "Motivo").andExpect(status().isCreated());
        }

        @Test
        @DisplayName("deve exigir autenticação")
        void shouldRequireAuthentication() throws Exception {
            Long orderId = saveOrder(ServiceOrderStatus.OPEN, mechanic);

            mockMvc.perform(post("/service-orders/" + orderId + "/cancellation-requests")
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("{\"reason\":\"Motivo\"}"))
                    .andExpect(status().isUnauthorized());
        }

        @Test
        @DisplayName("não deve aceitar solicitação de outro mecânico nem de OS sem responsável")
        void shouldForbidAnotherMechanicAndUnassignedOrder() throws Exception {
            Long assigned = saveOrder(ServiceOrderStatus.OPEN, mechanic);
            Long unassigned = saveOrder(ServiceOrderStatus.OPEN, null);

            requestCancellation(assigned, otherMechanic, "Motivo")
                    .andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.message").value("Apenas o mecânico responsável pode alterar esta OS"));
            requestCancellation(unassigned, mechanic, "Motivo").andExpect(status().isForbidden());

            assertThat(cancellationRequestRepository.count()).isZero();
        }

        @Test
        @DisplayName("deve exigir o motivo, não vazio e com até 255 caracteres")
        void shouldRequireReason() throws Exception {
            Long orderId = saveOrder(ServiceOrderStatus.OPEN, mechanic);

            postRequest(orderId, mechanic, "{}")
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.errors.reason").value("Motivo do cancelamento é obrigatório"));
            requestCancellation(orderId, mechanic, "   ")
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.errors.reason").value("Motivo do cancelamento é obrigatório"));
            requestCancellation(orderId, mechanic, "a".repeat(256))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.errors.reason")
                            .value("Motivo do cancelamento deve ter no máximo 255 caracteres"));
            assertThat(cancellationRequestRepository.count()).isZero();

            requestCancellation(orderId, mechanic, "a".repeat(255)).andExpect(status().isCreated());
        }

        @ParameterizedTest
        @EnumSource(value = ServiceOrderStatus.class, names = { "COMPLETED", "CANCELLED", "REJECTED" })
        @DisplayName("não deve aceitar solicitação de OS que não pode mais ser cancelada")
        void shouldRejectNonCancellableOrder(ServiceOrderStatus status) throws Exception {
            Long orderId = saveOrder(status, mechanic);

            requestCancellation(orderId, mechanic, "Motivo")
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.message").value("Só é possível solicitar o cancelamento de uma OS com "
                            + "status ORÇAMENTO, ABERTA, EM ANDAMENTO ou AGUARDANDO PEÇAS"));
            assertThat(cancellationRequestRepository.count()).isZero();
        }

        @ParameterizedTest
        @EnumSource(value = ServiceOrderStatus.class, names = { "QUOTE", "OPEN", "IN_PROGRESS", "WAITING_PARTS" })
        @DisplayName("deve aceitar solicitação nos status que permitem cancelar")
        void shouldAcceptCancellableStatuses(ServiceOrderStatus status) throws Exception {
            Long orderId = saveOrder(status, mechanic);

            requestCancellation(orderId, mechanic, "Motivo").andExpect(status().isCreated());
        }

        @Test
        @DisplayName("não deve aceitar uma segunda solicitação enquanto há uma pendente")
        void shouldRejectSecondPendingRequest() throws Exception {
            Long orderId = saveOrder(ServiceOrderStatus.OPEN, mechanic);
            requestCancellation(orderId, mechanic, "Primeira").andExpect(status().isCreated());

            requestCancellation(orderId, operator, "Segunda")
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.message").value("Já existe uma solicitação de cancelamento pendente para esta OS"));

            assertThat(cancellationRequestRepository.count()).isEqualTo(1);
        }

        @Test
        @DisplayName("deve responder 404 quando a OS não existe")
        void shouldReturnNotFound() throws Exception {
            requestCancellation(99999L, admin, "Motivo").andExpect(status().isNotFound());
        }
    }

    @Nested
    @DisplayName("POST /service-orders/{id}/cancellation-requests/approval")
    class Approval {

        @ParameterizedTest
        @EnumSource(value = Role.class, names = { "ADMIN", "OPERADOR" })
        @DisplayName("deve cancelar a OS aprovada, devolver as peças ao estoque e fechar a solicitação como aprovada")
        void shouldCancelOrderAndRefundStock(Role role) throws Exception {
            User decider = createUser("decider@test.com", role);
            Long orderId = approvedOrderWithPart();
            assertThat(stockOf(oil)).isEqualTo(8);
            mockMvc.perform(post("/service-orders/" + orderId + "/items")
                    .header("Authorization", bearer(mechanic))
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("{\"type\":\"PART\",\"productId\":" + oil.getId()
                            + ",\"description\":\"Extra\",\"quantity\":1,\"unitPrice\":25}"))
                    .andExpect(status().isCreated())
                    .andExpect(jsonPath("$.hasPendingAddendum").value(true));
            requestCancellation(orderId, mechanic, "Cliente desistiu").andExpect(status().isCreated());

            approveCancellation(orderId, decider)
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.status").value("CANCELLED"))
                    .andExpect(jsonPath("$.cancellationRequestPending").value(false))
                    .andExpect(jsonPath("$.cancellationRequestReason").value(nullValue()))
                    .andExpect(jsonPath("$.cancellationRequestedByUserName").value(nullValue()))
                    .andExpect(jsonPath("$.cancellationRequestedAt").value(nullValue()));

            assertThat(stockOf(oil)).isEqualTo(10);
            List<StockMovement> movements = stockMovementRepository.findAll();
            assertThat(movements).hasSize(2);
            assertThat(movements).extracting(StockMovement::getReason)
                    .contains("Estorno - OS #" + orderId + " cancelada");
            history(orderId, admin)
                    .andExpect(jsonPath("$[0].status").value("APPROVED"))
                    .andExpect(jsonPath("$[0].decidedByUserId").value(decider.getId()))
                    .andExpect(jsonPath("$[0].decidedByUserName").value("decider@test.com"))
                    .andExpect(jsonPath("$[0].decidedAt").isNotEmpty());
        }

        @Test
        @DisplayName("deve cancelar um orçamento sem mexer no estoque")
        void shouldCancelQuoteWithoutTouchingStock() throws Exception {
            Long orderId = quoteWithPart();
            requestCancellation(orderId, mechanic, "Cliente desistiu").andExpect(status().isCreated());

            approveCancellation(orderId, operator)
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.status").value("CANCELLED"));

            assertThat(stockOf(oil)).isEqualTo(10);
            assertThat(stockMovementRepository.count()).isZero();
        }

        @Test
        @DisplayName("não deve deixar nenhum mecânico decidir, nem o responsável")
        void shouldForbidMechanicToDecide() throws Exception {
            Long orderId = saveOrder(ServiceOrderStatus.OPEN, mechanic);
            requestCancellation(orderId, mechanic, "Motivo").andExpect(status().isCreated());

            for (User user : List.of(mechanic, otherMechanic)) {
                approveCancellation(orderId, user).andExpect(status().isForbidden());
                denyCancellation(orderId, user, "{}").andExpect(status().isForbidden());
            }

            assertThat(statusOf(orderId)).isEqualTo(ServiceOrderStatus.OPEN);
            assertThat(pendingCount(orderId)).isEqualTo(1);
        }

        @Test
        @DisplayName("deve exigir autenticação")
        void shouldRequireAuthentication() throws Exception {
            Long orderId = saveOrder(ServiceOrderStatus.OPEN, mechanic);

            mockMvc.perform(post("/service-orders/" + orderId + "/cancellation-requests/approval"))
                    .andExpect(status().isUnauthorized());
        }

        @Test
        @DisplayName("não deve aprovar quando não há solicitação pendente")
        void shouldRejectWithoutPendingRequest() throws Exception {
            Long orderId = saveOrder(ServiceOrderStatus.OPEN, mechanic);

            approveCancellation(orderId, admin)
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.message").value("Não há solicitação de cancelamento pendente para esta OS"));

            assertThat(statusOf(orderId)).isEqualTo(ServiceOrderStatus.OPEN);
        }

        @Test
        @DisplayName("não deve aprovar a mesma solicitação duas vezes nem devolver o estoque duas vezes")
        void shouldNotApproveTwice() throws Exception {
            Long orderId = approvedOrderWithPart();
            requestCancellation(orderId, mechanic, "Motivo").andExpect(status().isCreated());
            approveCancellation(orderId, admin).andExpect(status().isOk());

            approveCancellation(orderId, admin).andExpect(status().isBadRequest());

            assertThat(stockOf(oil)).isEqualTo(10);
        }

        @Test
        @DisplayName("deve responder 404 quando a OS não existe")
        void shouldReturnNotFound() throws Exception {
            approveCancellation(99999L, admin).andExpect(status().isNotFound());
        }
    }

    @Nested
    @DisplayName("POST /service-orders/{id}/cancellation-requests/denial")
    class Denial {

        @ParameterizedTest
        @EnumSource(value = Role.class, names = { "ADMIN", "OPERADOR" })
        @DisplayName("deve negar a solicitação com motivo e deixar a OS como estava")
        void shouldDenyRequest(Role role) throws Exception {
            User decider = createUser("decider@test.com", role);
            Long orderId = approvedOrderWithPart();
            requestCancellation(orderId, mechanic, "Cliente desistiu").andExpect(status().isCreated());

            denyCancellation(orderId, decider, "{\"reason\":\"  Peça já foi comprada  \"}")
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.status").value("OPEN"))
                    .andExpect(jsonPath("$.cancellationRequestPending").value(false));

            assertThat(statusOf(orderId)).isEqualTo(ServiceOrderStatus.OPEN);
            assertThat(stockOf(oil)).isEqualTo(8);
            history(orderId, admin)
                    .andExpect(jsonPath("$[0].status").value("DENIED"))
                    .andExpect(jsonPath("$[0].decidedByUserId").value(decider.getId()))
                    .andExpect(jsonPath("$[0].decisionReason").value("Peça já foi comprada"));
        }

        @Test
        @DisplayName("deve negar sem corpo e com motivo vazio")
        void shouldDenyWithoutReason() throws Exception {
            Long first = saveOrder(ServiceOrderStatus.OPEN, mechanic);
            Long second = saveOrder(ServiceOrderStatus.OPEN, mechanic);
            requestCancellation(first, mechanic, "Motivo").andExpect(status().isCreated());
            requestCancellation(second, mechanic, "Motivo").andExpect(status().isCreated());

            mockMvc.perform(post("/service-orders/" + first + "/cancellation-requests/denial")
                    .header("Authorization", bearer(operator)))
                    .andExpect(status().isOk());
            denyCancellation(second, operator, "{\"reason\":\"   \"}").andExpect(status().isOk());

            assertThat(cancellationRequestRepository.findAll())
                    .hasSize(2)
                    .allSatisfy(request -> assertThat(request.getDecisionReason()).isNull());
        }

        @Test
        @DisplayName("não deve aceitar motivo com mais de 255 caracteres")
        void shouldRejectLongReason() throws Exception {
            Long orderId = saveOrder(ServiceOrderStatus.OPEN, mechanic);
            requestCancellation(orderId, mechanic, "Motivo").andExpect(status().isCreated());

            denyCancellation(orderId, admin, "{\"reason\":\"" + "a".repeat(256) + "\"}")
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.errors.reason").value("Motivo da negativa deve ter no máximo 255 caracteres"));

            assertThat(pendingCount(orderId)).isEqualTo(1);
        }

        @Test
        @DisplayName("não deve negar quando não há solicitação pendente")
        void shouldRejectWithoutPendingRequest() throws Exception {
            Long orderId = saveOrder(ServiceOrderStatus.OPEN, mechanic);

            denyCancellation(orderId, admin, "{}")
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.message").value("Não há solicitação de cancelamento pendente para esta OS"));
        }

        @Test
        @DisplayName("deve permitir uma nova solicitação depois da negativa e manter o histórico")
        void shouldAllowNewRequestAfterDenial() throws Exception {
            Long orderId = saveOrder(ServiceOrderStatus.OPEN, mechanic);
            requestCancellation(orderId, mechanic, "Primeira").andExpect(status().isCreated());
            denyCancellation(orderId, admin, "{\"reason\":\"Não\"}").andExpect(status().isOk());

            requestCancellation(orderId, mechanic, "Segunda").andExpect(status().isCreated());

            history(orderId, mechanic)
                    .andExpect(jsonPath("$", hasSize(2)))
                    .andExpect(jsonPath("$[0].reason").value("Primeira"))
                    .andExpect(jsonPath("$[0].status").value("DENIED"))
                    .andExpect(jsonPath("$[1].reason").value("Segunda"))
                    .andExpect(jsonPath("$[1].status").value("PENDING"));
        }
    }

    @Nested
    @DisplayName("solicitação pendente quando a OS termina por outro caminho")
    class AutomaticClosing {

        @Test
        @DisplayName("deve fechar sozinha a solicitação quando admin ou operador cancela a OS direto")
        void shouldCloseWhenStaffCancelsDirectly() throws Exception {
            Long orderId = saveOrder(ServiceOrderStatus.IN_PROGRESS, mechanic);
            requestCancellation(orderId, mechanic, "Motivo").andExpect(status().isCreated());

            changeStatus(orderId, "CANCELLED", operator)
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.cancellationRequestPending").value(false));

            assertClosedAutomatically(orderId, "Encerrada automaticamente: a OS foi cancelada");
        }

        @Test
        @DisplayName("deve fechar sozinha a solicitação quando a OS é concluída")
        void shouldCloseWhenOrderIsCompleted() throws Exception {
            Long orderId = saveOrderWithServiceItem(ServiceOrderStatus.IN_PROGRESS);
            requestCancellation(orderId, mechanic, "Motivo").andExpect(status().isCreated());

            changeStatus(orderId, "COMPLETED", mechanic)
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.status").value("COMPLETED"))
                    .andExpect(jsonPath("$.cancellationRequestPending").value(false));

            assertClosedAutomatically(orderId, "Encerrada automaticamente: a OS foi concluída");
        }

        @Test
        @DisplayName("deve fechar sozinha a solicitação quando o orçamento é recusado")
        void shouldCloseWhenQuoteIsRejected() throws Exception {
            Long orderId = saveOrder(ServiceOrderStatus.QUOTE, mechanic);
            requestCancellation(orderId, mechanic, "Motivo").andExpect(status().isCreated());

            mockMvc.perform(post("/service-orders/" + orderId + "/rejection")
                    .header("Authorization", bearer(operator)))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.status").value("REJECTED"))
                    .andExpect(jsonPath("$.cancellationRequestPending").value(false));

            assertClosedAutomatically(orderId, "Encerrada automaticamente: o orçamento da OS foi recusado");
        }

        @Test
        @DisplayName("deve manter a solicitação pendente enquanto a OS continua podendo ser cancelada")
        void shouldKeepRequestWhileOrderStaysCancellable() throws Exception {
            Long orderId = saveOrder(ServiceOrderStatus.IN_PROGRESS, mechanic);
            requestCancellation(orderId, mechanic, "Motivo").andExpect(status().isCreated());

            changeStatus(orderId, "WAITING_PARTS", mechanic)
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.cancellationRequestPending").value(true));

            assertThat(pendingCount(orderId)).isEqualTo(1);
        }

        @Test
        @DisplayName("deve manter solicitacao pendente durante aditivo")
        void shouldKeepRequestWithPendingAddendum() throws Exception {
            Long orderId = approvedOrderWithPart();
            requestCancellation(orderId, mechanic, "Motivo").andExpect(status().isCreated());

            mockMvc.perform(post("/service-orders/" + orderId + "/items")
                    .header("Authorization", bearer(mechanic))
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(serviceItemJson()))
                    .andExpect(status().isCreated())
                    .andExpect(jsonPath("$.status").value("OPEN"))
                    .andExpect(jsonPath("$.cancellationRequestPending").value(true));
        }

        private void assertClosedAutomatically(Long orderId, String reason) throws Exception {
            history(orderId, admin)
                    .andExpect(jsonPath("$", hasSize(1)))
                    .andExpect(jsonPath("$[0].status").value("DENIED"))
                    .andExpect(jsonPath("$[0].decidedByUserId").value(nullValue()))
                    .andExpect(jsonPath("$[0].decidedByUserName").value(nullValue()))
                    .andExpect(jsonPath("$[0].decidedAt").isNotEmpty())
                    .andExpect(jsonPath("$[0].decisionReason").value(reason));
            assertThat(pendingCount(orderId)).isZero();
        }
    }

    @Nested
    @DisplayName("GET /service-orders/{id}/cancellation-requests")
    class History {

        @Test
        @DisplayName("deve listar o histórico para qualquer usuário autenticado, do mais antigo ao mais novo")
        void shouldListHistoryForAnyUser() throws Exception {
            Long orderId = saveOrder(ServiceOrderStatus.OPEN, mechanic);
            requestCancellation(orderId, mechanic, "Primeira").andExpect(status().isCreated());
            denyCancellation(orderId, admin, "{}").andExpect(status().isOk());
            requestCancellation(orderId, operator, "Segunda").andExpect(status().isCreated());

            for (User user : List.of(admin, operator, mechanic, otherMechanic)) {
                history(orderId, user)
                        .andExpect(status().isOk())
                        .andExpect(jsonPath("$", hasSize(2)))
                        .andExpect(jsonPath("$[0].serviceOrderId").value(orderId))
                        .andExpect(jsonPath("$[0].reason").value("Primeira"))
                        .andExpect(jsonPath("$[1].reason").value("Segunda"))
                        .andExpect(jsonPath("$[1].requestedByUserName").value("operator@test.com"));
            }
        }

        @Test
        @DisplayName("deve devolver lista vazia quando nunca houve solicitação")
        void shouldReturnEmptyList() throws Exception {
            Long orderId = saveOrder(ServiceOrderStatus.OPEN, mechanic);

            history(orderId, admin).andExpect(status().isOk()).andExpect(jsonPath("$", hasSize(0)));
        }

        @Test
        @DisplayName("deve exigir autenticação e responder 404 quando a OS não existe")
        void shouldRequireAuthenticationAndFindOrder() throws Exception {
            Long orderId = saveOrder(ServiceOrderStatus.OPEN, mechanic);

            mockMvc.perform(get("/service-orders/" + orderId + "/cancellation-requests"))
                    .andExpect(status().isUnauthorized());
            history(99999L, admin).andExpect(status().isNotFound());
        }
    }

    @Nested
    @DisplayName("GET /service-orders")
    class Listing {

        @Test
        @DisplayName("deve filtrar as OS com solicitação de cancelamento pendente")
        void shouldFilterByCancellationRequested() throws Exception {
            Long pending = saveOrder(ServiceOrderStatus.OPEN, mechanic);
            Long denied = saveOrder(ServiceOrderStatus.OPEN, mechanic);
            saveOrder(ServiceOrderStatus.OPEN, mechanic);
            requestCancellation(pending, mechanic, "Motivo").andExpect(status().isCreated());
            requestCancellation(denied, mechanic, "Motivo").andExpect(status().isCreated());
            denyCancellation(denied, admin, "{}").andExpect(status().isOk());

            list("cancellationRequested", "true")
                    .andExpect(jsonPath("$.totalElements").value(1))
                    .andExpect(jsonPath("$.content[0].id").value(pending))
                    .andExpect(jsonPath("$.content[0].cancellationRequestPending").value(true))
                    .andExpect(jsonPath("$.content[0].cancellationRequestReason").value("Motivo"))
                    .andExpect(jsonPath("$.content[0].cancellationRequestedByUserName").value("mechanic@test.com"));
            list("cancellationRequested", "false")
                    .andExpect(jsonPath("$.totalElements").value(2))
                    .andExpect(jsonPath("$.content[0].cancellationRequestPending").value(false))
                    .andExpect(jsonPath("$.content[0].cancellationRequestReason").value(nullValue()));
            mockMvc.perform(authorized(get("/service-orders")))
                    .andExpect(jsonPath("$.totalElements").value(3));
        }

        @Test
        @DisplayName("deve combinar o filtro com status e responsável")
        void shouldCombineFilters() throws Exception {
            Long openOrder = saveOrder(ServiceOrderStatus.OPEN, mechanic);
            Long progressOrder = saveOrder(ServiceOrderStatus.IN_PROGRESS, otherMechanic);
            requestCancellation(openOrder, admin, "Motivo").andExpect(status().isCreated());
            requestCancellation(progressOrder, admin, "Motivo").andExpect(status().isCreated());

            mockMvc.perform(authorized(get("/service-orders"))
                    .param("cancellationRequested", "true")
                    .param("status", "OPEN")
                    .param("responsibleId", mechanic.getId().toString()))
                    .andExpect(jsonPath("$.totalElements").value(1))
                    .andExpect(jsonPath("$.content[0].id").value(openOrder));
        }

        @Test
        @DisplayName("deve mostrar a solicitação pendente também no detalhe e no histórico do veículo")
        void shouldExposePendingRequestOnDetailAndVehicleHistory() throws Exception {
            Long orderId = saveOrder(ServiceOrderStatus.OPEN, mechanic);
            requestCancellation(orderId, mechanic, "Motivo").andExpect(status().isCreated());

            mockMvc.perform(get("/service-orders/" + orderId).header("Authorization", bearer(operator)))
                    .andExpect(jsonPath("$.cancellationRequestPending").value(true))
                    .andExpect(jsonPath("$.cancellationRequestReason").value("Motivo"));
            mockMvc.perform(authorized(get("/service-orders/vehicle/" + vehicle.getId())))
                    .andExpect(jsonPath("$.content[0].cancellationRequestPending").value(true));
        }

        private ResultActions list(String param, String value) throws Exception {
            return mockMvc.perform(authorized(get("/service-orders")).param(param, value));
        }
    }

    private ServiceOrderStatus statusOf(Long orderId) {
        return serviceOrderRepository.findById(orderId).orElseThrow().getStatus();
    }

    private int stockOf(Product product) {
        return productRepository.findById(product.getId()).orElseThrow().getStockQuantity();
    }

    private long pendingCount(Long orderId) {
        return cancellationRequestRepository.findAll().stream()
                .filter(request -> request.getServiceOrder().getId().equals(orderId))
                .filter(ServiceOrderCancellationRequest::isPending)
                .count();
    }

    private Long saveOrder(ServiceOrderStatus status, User responsible) {
        return serviceOrderRepository.save(ServiceOrder.builder()
                .client(client)
                .vehicle(vehicle)
                .user(admin)
                .responsible(responsible)
                .status(status)
                .build()).getId();
    }

    private Long saveOrderWithServiceItem(ServiceOrderStatus status) {
        ServiceOrder order = ServiceOrder.builder()
                .client(client)
                .vehicle(vehicle)
                .user(admin)
                .responsible(mechanic)
                .status(status)
                .build();
        order.getItems().add(ServiceOrderItem.builder()
                .serviceOrder(order)
                .type(ServiceOrderItemType.SERVICE)
                .description("Troca de óleo")
                .quantity(1)
                .unitPrice(new BigDecimal("80.00"))
                .totalPrice(new BigDecimal("80.00"))
                .build());
        return serviceOrderRepository.save(order).getId();
    }

    private Long quoteWithPart() throws Exception {
        String body = mockMvc.perform(authorized(post("/service-orders"))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"clientId\":" + client.getId() + ",\"vehicleId\":" + vehicle.getId()
                        + ",\"responsibleId\":" + mechanic.getId() + ",\"items\":[" + partItemJson() + "]}"))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        return objectMapper.readTree(body).get("id").asLong();
    }

    private Long approvedOrderWithPart() throws Exception {
        Long orderId = quoteWithPart();
        mockMvc.perform(authorized(post("/service-orders/" + orderId + "/approval"))).andExpect(status().isOk());
        return orderId;
    }

    private String partItemJson() {
        return "{\"type\":\"PART\",\"productId\":" + oil.getId()
                + ",\"description\":\"Óleo 10W40\",\"quantity\":2,\"unitPrice\":45.00}";
    }

    private String serviceItemJson() {
        return "{\"type\":\"SERVICE\",\"description\":\"Troca de óleo\",\"quantity\":1,\"unitPrice\":80.00}";
    }

    private ResultActions requestCancellation(Long orderId, User user, String reason) throws Exception {
        String quoted = objectMapper.writeValueAsString(reason);
        return postRequest(orderId, user, "{\"reason\":" + quoted + "}");
    }

    private ResultActions postRequest(Long orderId, User user, String body) throws Exception {
        return mockMvc.perform(post("/service-orders/" + orderId + "/cancellation-requests")
                .header("Authorization", bearer(user))
                .contentType(MediaType.APPLICATION_JSON)
                .content(body));
    }

    private ResultActions approveCancellation(Long orderId, User user) throws Exception {
        return mockMvc.perform(post("/service-orders/" + orderId + "/cancellation-requests/approval")
                .header("Authorization", bearer(user)));
    }

    private ResultActions denyCancellation(Long orderId, User user, String body) throws Exception {
        return mockMvc.perform(post("/service-orders/" + orderId + "/cancellation-requests/denial")
                .header("Authorization", bearer(user))
                .contentType(MediaType.APPLICATION_JSON)
                .content(body));
    }

    private ResultActions history(Long orderId, User user) throws Exception {
        return mockMvc.perform(get("/service-orders/" + orderId + "/cancellation-requests")
                .header("Authorization", bearer(user)));
    }

    private ResultActions changeStatus(Long orderId, String target, User user) throws Exception {
        return mockMvc.perform(patch("/service-orders/" + orderId + "/status")
                .header("Authorization", bearer(user))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"status\":\"" + target + "\"}"));
    }
}
