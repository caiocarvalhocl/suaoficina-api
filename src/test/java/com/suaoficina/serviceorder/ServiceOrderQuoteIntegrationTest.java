package com.suaoficina.serviceorder;

import com.suaoficina.IntegrationTest;
import com.suaoficina.client.Client;
import com.suaoficina.product.MovementType;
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
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class ServiceOrderQuoteIntegrationTest extends IntegrationTest {

    private Client client;
    private Vehicle vehicle;
    private Product oil;
    private Product filter;
    private User operator;
    private User mechanic;

    @BeforeEach
    void setUp() {
        operator = createUser("operator@test.com", Role.OPERADOR);
        mechanic = createUser("mechanic@test.com", Role.MECANICO);
        client = clientRepository.save(Client.builder().name("Cliente").build());
        vehicle = vehicleRepository.save(Vehicle.builder()
                .client(client)
                .licensePlate("ABC1234")
                .brand("Honda")
                .model("CG 160")
                .build());
        oil = saveProduct("Óleo 10W40", 10, "20.00");
        filter = saveProduct("Filtro", 5, "8.00");
    }

    @Nested
    @DisplayName("POST /service-orders")
    class Create {

        @Test
        void shouldAllowClientAndVehicleChangeInQuote() throws Exception {
            Long id = quoteWith(serviceJson());
            Client other = clientRepository.save(Client.builder().name("Outro").build());
            Vehicle otherVehicle = vehicleRepository.save(Vehicle.builder()
                    .client(other).licensePlate("XYZ9876").brand("Honda").model("Biz").build());
            mockMvc.perform(authorized(put("/service-orders/" + id))
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"clientId\":" + other.getId() + ",\"vehicleId\":" + otherVehicle.getId() + "}"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.status").value("QUOTE"))
                    .andExpect(jsonPath("$.clientId").value(other.getId()))
                    .andExpect(jsonPath("$.vehicleId").value(otherVehicle.getId()));
        }

        @Test
        @DisplayName("deve abrir a OS como orçamento, sem dados de aprovação")
        void shouldOpenOrderAsQuote() throws Exception {
            createOrder(admin, "")
                    .andExpect(status().isCreated())
                    .andExpect(jsonPath("$.status").value("QUOTE"))
                    .andExpect(jsonPath("$.approvedAt").value(nullValue()))
                    .andExpect(jsonPath("$.approvedByUserId").value(nullValue()))
                    .andExpect(jsonPath("$.approvedByUserName").value(nullValue()))
                    .andExpect(jsonPath("$.approvedTotal").value(nullValue()));
        }

        @Test
        @DisplayName("deve calcular os totais do orçamento sem baixar o estoque das peças")
        void shouldCalculateTotalsWithoutTouchingStock() throws Exception {
            createOrder(admin, "," + itemsJson(partJson(oil, 2), serviceJson()))
                    .andExpect(status().isCreated())
                    .andExpect(jsonPath("$.status").value("QUOTE"))
                    .andExpect(jsonPath("$.partsAmount").value(90.00))
                    .andExpect(jsonPath("$.servicesAmount").value(80.00))
                    .andExpect(jsonPath("$.totalAmount").value(170.00))
                    .andExpect(jsonPath("$.items[0].unitCost").value(20.00));

            assertThat(stockOf(oil)).isEqualTo(10);
            assertThat(stockMovementRepository.count()).isZero();
        }

        @Test
        @DisplayName("deve aceitar no orçamento uma peça acima do estoque atual")
        void shouldAcceptPartAboveCurrentStock() throws Exception {
            createOrder(admin, "," + itemsJson(partJson(oil, 11))).andExpect(status().isCreated());

            assertThat(stockOf(oil)).isEqualTo(10);
        }

        @Test
        @DisplayName("deve recusar peça de produto inativo no orçamento")
        void shouldRejectInactiveProduct() throws Exception {
            oil.setActive(false);
            productRepository.save(oil);

            createOrder(admin, "," + itemsJson(partJson(oil, 1)))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.message").value("Produto inativo"));

            assertThat(serviceOrderRepository.count()).isZero();
        }
    }

    @Nested
    @DisplayName("POST /service-orders/{id}/approval")
    class Approve {

        @ParameterizedTest
        @EnumSource(value = Role.class, names = { "ADMIN", "OPERADOR" })
        @DisplayName("deve aprovar o orçamento, baixar o estoque e registrar quem, quando e o total")
        void shouldApproveQuote(Role role) throws Exception {
            User approver = createUser("approver@test.com", role);
            Long orderId = quoteWith(partJson(oil, 2), partJson(filter, 1), serviceJson());

            approve(orderId, approver)
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.status").value("OPEN"))
                    .andExpect(jsonPath("$.approvedAt").isNotEmpty())
                    .andExpect(jsonPath("$.approvedByUserId").value(approver.getId()))
                    .andExpect(jsonPath("$.approvedByUserName").value("approver@test.com"))
                    .andExpect(jsonPath("$.approvedTotal").value(184.00))
                    .andExpect(jsonPath("$.totalAmount").value(184.00));

            assertThat(stockOf(oil)).isEqualTo(8);
            assertThat(stockOf(filter)).isEqualTo(4);
            List<StockMovement> movements = stockMovementRepository.findAll();
            assertThat(movements).hasSize(2).allSatisfy(movement -> {
                assertThat(movement.getType()).isEqualTo(MovementType.OUT);
                assertThat(movement.getServiceOrder().getId()).isEqualTo(orderId);
                assertThat(movement.getReason()).isEqualTo("Saída automática - OS #" + orderId + " aprovada");
                assertThat(movement.getUser().getId()).isEqualTo(approver.getId());
            });
        }

        @Test
        @DisplayName("deve guardar a decisão no histórico e expor o total do momento da aprovação")
        void shouldRecordDecision() throws Exception {
            Long orderId = quoteWith(partJson(oil, 1));

            approve(orderId, operator).andExpect(status().isOk());

            decisions(orderId, admin)
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$", hasSize(1)))
                    .andExpect(jsonPath("$[0].decision").value("APPROVED"))
                    .andExpect(jsonPath("$[0].serviceOrderId").value(orderId))
                    .andExpect(jsonPath("$[0].decidedByUserId").value(operator.getId()))
                    .andExpect(jsonPath("$[0].decidedByUserName").value("operator@test.com"))
                    .andExpect(jsonPath("$[0].decidedAt").isNotEmpty())
                    .andExpect(jsonPath("$[0].totalAmount").value(45.00))
                    .andExpect(jsonPath("$[0].reason").value(nullValue()));
        }

        @Test
        @DisplayName("não deve aprovar quando falta estoque de uma peça e deve deixar tudo como estava")
        void shouldApproveAtomically() throws Exception {
            Long orderId = quoteWith(partJson(oil, 2), partJson(filter, 6));

            approve(orderId, admin)
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.message").value("Estoque insuficiente. Disponível: 5"));

            assertThat(stockOf(oil)).isEqualTo(10);
            assertThat(stockOf(filter)).isEqualTo(5);
            assertThat(stockMovementRepository.count()).isZero();
            assertThat(serviceOrderDecisionRepository.count()).isZero();
            getOrder(orderId, admin)
                    .andExpect(jsonPath("$.status").value("QUOTE"))
                    .andExpect(jsonPath("$.approvedAt").value(nullValue()));
        }

        @Test
        @DisplayName("deve aprovar depois que o estoque é reposto")
        void shouldApproveAfterStockIsReplenished() throws Exception {
            Long orderId = quoteWith(partJson(oil, 12));
            approve(orderId, admin).andExpect(status().isBadRequest());

            oil.setStockQuantity(12);
            productRepository.save(oil);

            approve(orderId, admin).andExpect(status().isOk());
            assertThat(stockOf(oil)).isZero();
        }

        @Test
        @DisplayName("não deve deixar o mecânico aprovar, nem o responsável pela OS")
        void shouldForbidMechanic() throws Exception {
            Long orderId = quoteWith(partJson(oil, 1));
            setResponsible(orderId, mechanic);

            approve(orderId, mechanic).andExpect(status().isForbidden());

            assertThat(stockOf(oil)).isEqualTo(10);
            getOrder(orderId, admin).andExpect(jsonPath("$.status").value("QUOTE"));
        }

        @Test
        @DisplayName("deve exigir autenticação")
        void shouldRequireAuthentication() throws Exception {
            Long orderId = quoteWith(serviceJson());

            mockMvc.perform(post("/service-orders/" + orderId + "/approval")).andExpect(status().isUnauthorized());
        }

        @ParameterizedTest
        @EnumSource(value = ServiceOrderStatus.class, names = { "QUOTE" }, mode = EnumSource.Mode.EXCLUDE)
        @DisplayName("não deve aprovar OS que não está em orçamento")
        void shouldRejectApprovalOutsideQuote(ServiceOrderStatus status) throws Exception {
            Long orderId = saveOrder(status);

            approve(orderId, admin)
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.message").value("Só pode ser aprovada uma OS com status ORÇAMENTO"));
        }

        @Test
        @DisplayName("não deve aprovar a mesma OS duas vezes nem baixar o estoque duas vezes")
        void shouldNotApproveTwice() throws Exception {
            Long orderId = quoteWith(partJson(oil, 2));
            approve(orderId, admin).andExpect(status().isOk());

            approve(orderId, admin).andExpect(status().isBadRequest());

            assertThat(stockOf(oil)).isEqualTo(8);
            assertThat(serviceOrderDecisionRepository.count()).isEqualTo(1);
        }

        @ParameterizedTest
        @EnumSource(value = Role.class, names = { "ADMIN", "OPERADOR" })
        @DisplayName("deve aprovar orçamento sem itens, sem mexer no estoque e registrando a decisão com total zero")
        void shouldApproveQuoteWithoutItems(Role role) throws Exception {
            User approver = createUser("approver@test.com", role);
            Long orderId = quoteWith();

            approve(orderId, approver)
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.status").value("OPEN"))
                    .andExpect(jsonPath("$.approvedByUserId").value(approver.getId()))
                    .andExpect(jsonPath("$.approvedTotal").value(0))
                    .andExpect(jsonPath("$.items", hasSize(0)));

            assertThat(stockMovementRepository.count()).isZero();
            decisions(orderId, admin)
                    .andExpect(jsonPath("$", hasSize(1)))
                    .andExpect(jsonPath("$[0].decision").value("APPROVED"))
                    .andExpect(jsonPath("$[0].totalAmount").value(0));
        }

        @Test
        @DisplayName("deve criar aditivo para o primeiro item")
        void shouldCreateAddendumForFirstItem() throws Exception {
            Long orderId = quoteWith();
            approve(orderId, operator).andExpect(status().isOk());

            addItem(orderId, serviceJson(), operator)
                    .andExpect(status().isCreated())
                    .andExpect(jsonPath("$.status").value("OPEN"))
                    .andExpect(jsonPath("$.approvedAt").isNotEmpty())
                    .andExpect(jsonPath("$.approvedTotal").value(0))
                    .andExpect(jsonPath("$.hasPendingAddendum").value(true));

            approve(orderId, operator)
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.status").value("OPEN"))
                    .andExpect(jsonPath("$.approvedTotal").value(80.00));
            decisions(orderId, admin).andExpect(jsonPath("$", hasSize(2)));
        }

        @Test
        @DisplayName("não deve concluir a OS aprovada sem itens")
        void shouldNotCompleteApprovedOrderWithoutItems() throws Exception {
            Long orderId = quoteWith();
            approve(orderId, operator).andExpect(status().isOk());
            changeStatus(orderId, "IN_PROGRESS", operator).andExpect(status().isOk());

            changeStatus(orderId, "COMPLETED", operator)
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.message").value("Não é possível concluir uma OS sem itens"));
        }

        @Test
        @DisplayName("deve responder 404 quando a OS não existe")
        void shouldReturnNotFound() throws Exception {
            approve(99999L, admin).andExpect(status().isNotFound());
        }
    }

    @Nested
    @DisplayName("POST /service-orders/{id}/rejection")
    class Reject {

        @ParameterizedTest
        @EnumSource(value = Role.class, names = { "ADMIN", "OPERADOR" })
        @DisplayName("deve recusar o orçamento com motivo, sem mexer no estoque")
        void shouldRejectQuote(Role role) throws Exception {
            User decider = createUser("decider@test.com", role);
            Long orderId = quoteWith(partJson(oil, 2));

            reject(orderId, decider, "{\"reason\":\"  Cliente achou caro  \"}")
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.status").value("REJECTED"))
                    .andExpect(jsonPath("$.approvedAt").value(nullValue()));

            assertThat(stockOf(oil)).isEqualTo(10);
            assertThat(stockMovementRepository.count()).isZero();
            decisions(orderId, admin)
                    .andExpect(jsonPath("$", hasSize(1)))
                    .andExpect(jsonPath("$[0].decision").value("REJECTED"))
                    .andExpect(jsonPath("$[0].decidedByUserId").value(decider.getId()))
                    .andExpect(jsonPath("$[0].totalAmount").value(90.00))
                    .andExpect(jsonPath("$[0].reason").value("Cliente achou caro"));
        }

        @Test
        @DisplayName("deve recusar o orçamento sem corpo e com motivo vazio")
        void shouldRejectQuoteWithoutReason() throws Exception {
            Long first = quoteWith(serviceJson());
            Long second = quoteWith(serviceJson());

            mockMvc.perform(post("/service-orders/" + first + "/rejection")
                    .header("Authorization", bearer(operator)))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.status").value("REJECTED"));
            reject(second, operator, "{\"reason\":\"   \"}").andExpect(status().isOk());

            assertThat(serviceOrderDecisionRepository.findAll())
                    .hasSize(2)
                    .allSatisfy(decision -> assertThat(decision.getReason()).isNull());
        }

        @Test
        @DisplayName("não deve aceitar motivo com mais de 255 caracteres")
        void shouldRejectLongReason() throws Exception {
            Long orderId = quoteWith(serviceJson());

            reject(orderId, admin, "{\"reason\":\"" + "a".repeat(256) + "\"}")
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.errors.reason").value("Motivo da recusa deve ter no máximo 255 caracteres"));
            reject(orderId, admin, "{\"reason\":\"" + "a".repeat(255) + "\"}").andExpect(status().isOk());
        }

        @Test
        @DisplayName("não deve deixar o mecânico recusar, nem o responsável pela OS")
        void shouldForbidMechanic() throws Exception {
            Long orderId = quoteWith(serviceJson());
            setResponsible(orderId, mechanic);

            reject(orderId, mechanic, "{}").andExpect(status().isForbidden());

            getOrder(orderId, admin).andExpect(jsonPath("$.status").value("QUOTE"));
            assertThat(serviceOrderDecisionRepository.count()).isZero();
        }

        @ParameterizedTest
        @EnumSource(value = ServiceOrderStatus.class, names = { "QUOTE" }, mode = EnumSource.Mode.EXCLUDE)
        @DisplayName("não deve recusar OS que não está em orçamento")
        void shouldRejectOutsideQuote(ServiceOrderStatus status) throws Exception {
            Long orderId = saveOrder(status);

            reject(orderId, admin, "{}")
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.message").value("Só pode ser recusada uma OS com status ORÇAMENTO"));
        }

        @Test
        @DisplayName("deve manter a OS recusada como final, sem edição nem troca de status")
        void shouldKeepRejectedOrderFinal() throws Exception {
            Long orderId = quoteWith(serviceJson());
            reject(orderId, admin, "{}").andExpect(status().isOk());

            for (String target : new String[] { "QUOTE", "OPEN", "IN_PROGRESS", "CANCELLED", "REJECTED" }) {
                changeStatus(orderId, target, admin)
                        .andExpect(status().isBadRequest())
                        .andExpect(jsonPath("$.message").value("OS recusada não pode ter o status alterado"));
            }
            addItem(orderId, serviceJson(), admin).andExpect(status().isBadRequest());
            updateOrder(orderId, admin, ",\"notes\":\"x\"").andExpect(status().isBadRequest());
            approve(orderId, admin).andExpect(status().isBadRequest());
            getOrder(orderId, admin).andExpect(jsonPath("$.status").value("REJECTED"));
        }
    }

    @Nested
    @DisplayName("PATCH /service-orders/{id}/status")
    class ChangeStatus {

        @Test
        @DisplayName("deve cancelar o orçamento sem mexer no estoque")
        void shouldCancelQuoteWithoutStockEffect() throws Exception {
            Long orderId = quoteWith(partJson(oil, 2));

            changeStatus(orderId, "CANCELLED", admin)
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.status").value("CANCELLED"));

            assertThat(stockOf(oil)).isEqualTo(10);
            assertThat(stockMovementRepository.count()).isZero();
        }

        @Test
        @DisplayName("deve devolver o estoque ao cancelar uma OS aprovada")
        void shouldRestoreStockWhenCancellingApprovedOrder() throws Exception {
            Long orderId = quoteWith(partJson(oil, 2));
            approve(orderId, admin).andExpect(status().isOk());
            changeStatus(orderId, "IN_PROGRESS", admin).andExpect(status().isOk());

            changeStatus(orderId, "CANCELLED", admin)
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.approvedAt").isNotEmpty());

            assertThat(stockOf(oil)).isEqualTo(10);
            assertThat(stockMovementRepository.count()).isEqualTo(2);
        }

        @Test
        @DisplayName("deve devolver apenas o estoque aprovado no cancelamento")
        void shouldRestoreOnlyApprovedStockOnCancellation() throws Exception {
            Long orderId = quoteWith(partJson(oil, 2));
            approve(orderId, admin).andExpect(status().isOk());
            addItem(orderId, partJson(filter, 1), admin).andExpect(status().isCreated());

            changeStatus(orderId, "CANCELLED", admin).andExpect(status().isOk());

            assertThat(stockOf(oil)).isEqualTo(10);
            assertThat(stockOf(filter)).isEqualTo(5);
            assertThat(stockMovementRepository.count()).isEqualTo(2);
        }

        @ParameterizedTest
        @EnumSource(value = ServiceOrderStatus.class, names = { "OPEN", "REJECTED" })
        @DisplayName("não deve aprovar nem recusar o orçamento pela troca de status")
        void shouldRefuseDecisionThroughStatusChange(ServiceOrderStatus target) throws Exception {
            Long orderId = quoteWith(partJson(oil, 1));

            changeStatus(orderId, target.name(), admin)
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.message")
                            .value("Para aprovar ou recusar o orçamento, use as ações de aprovação e recusa"));

            assertThat(stockOf(oil)).isEqualTo(10);
            getOrder(orderId, admin).andExpect(jsonPath("$.status").value("QUOTE"));
        }

        @Test
        @DisplayName("não deve iniciar nem concluir um orçamento sem aprovação")
        void shouldRefuseStartingQuote() throws Exception {
            Long orderId = quoteWith(serviceJson());

            changeStatus(orderId, "IN_PROGRESS", admin).andExpect(status().isBadRequest());
            changeStatus(orderId, "COMPLETED", admin).andExpect(status().isBadRequest());
            changeStatus(orderId, "WAITING_PARTS", admin).andExpect(status().isBadRequest());
        }

        @Test
        @DisplayName("não deve voltar uma OS aberta para orçamento pela troca de status")
        void shouldRefuseManualReturnToQuote() throws Exception {
            Long orderId = quoteWith(serviceJson());
            approve(orderId, admin).andExpect(status().isOk());

            changeStatus(orderId, "QUOTE", admin)
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.message").value("Transição inválida: OPEN → QUOTE"));
        }

        @Test
        @DisplayName("deve percorrer o fluxo completo até a conclusão e o pagamento")
        void shouldRunFullFlow() throws Exception {
            Long orderId = quoteWith(partJson(oil, 1), serviceJson());
            approve(orderId, operator).andExpect(status().isOk());
            changeStatus(orderId, "IN_PROGRESS", operator).andExpect(status().isOk());
            changeStatus(orderId, "COMPLETED", operator)
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.approvedAt").isNotEmpty())
                    .andExpect(jsonPath("$.approvedTotal").value(125.00))
                    .andExpect(jsonPath("$.paymentStatus").value("UNPAID"));

            mockMvc.perform(post("/service-orders/" + orderId + "/payments")
                    .header("Authorization", bearer(operator))
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("{\"amount\":125.00,\"method\":\"PIX\"}"))
                    .andExpect(status().isCreated());
            getOrder(orderId, admin).andExpect(jsonPath("$.paymentStatus").value("PAID"));
        }
    }

    @Nested
    @DisplayName("alterações depois da aprovação")
    class AfterApproval {

        private Long orderId;

        @BeforeEach
        void approveOrder() throws Exception {
            orderId = quoteWith(partJson(oil, 2), serviceJson());
            approve(orderId, operator).andExpect(status().isOk());
        }

        @Test
        @DisplayName("deve adicionar item pendente sem movimentar estoque")
        void shouldAddPendingItem() throws Exception {
            addItem(orderId, partJson(filter, 1), admin)
                    .andExpect(status().isCreated())
                    .andExpect(jsonPath("$.status").value("OPEN"))
                    .andExpect(jsonPath("$.approvedAt").isNotEmpty())
                    .andExpect(jsonPath("$.approvedByUserId").value(operator.getId()))
                    .andExpect(jsonPath("$.approvedByUserName").isNotEmpty())
                    .andExpect(jsonPath("$.approvedTotal").value(170.00))
                    .andExpect(jsonPath("$.pendingAddendumTotal").value(14.00))
                    .andExpect(jsonPath("$.hasPendingAddendum").value(true))
                    .andExpect(jsonPath("$.totalAmount").value(184.00))
                    .andExpect(jsonPath("$.items", hasSize(3)));

            assertThat(stockOf(oil)).isEqualTo(8);
            assertThat(stockOf(filter)).isEqualTo(5);
            assertThat(stockMovementRepository.count()).isEqualTo(1);
            assertThat(auditEvents.findAll()).anySatisfy(event -> {
                assertThat(event.getEvent()).isEqualTo("ADDENDUM_ITEM_ADDED");
                assertThat(event.getDetails()).contains("orderId=" + orderId, "itemId=");
            });
        }

        @Test
        void shouldLimitAdvanceAndProtectPaidTotal() throws Exception {
            addItem(orderId, serviceJson(), admin).andExpect(status().isCreated());
            mockMvc.perform(authorized(post("/service-orders/{id}/payments", orderId))
                    .contentType(MediaType.APPLICATION_JSON).content("{\"amount\":171,\"method\":\"PIX\"}"))
                    .andExpect(status().isBadRequest());
            mockMvc.perform(authorized(post("/service-orders/{id}/payments", orderId))
                    .contentType(MediaType.APPLICATION_JSON).content("{\"amount\":170,\"method\":\"PIX\"}"))
                    .andExpect(status().isCreated());
            getOrder(orderId, admin).andExpect(jsonPath("$.paymentStatus").value("PAID"))
                    .andExpect(jsonPath("$.remainingAmount").value(0));
            mockMvc.perform(authorized(get("/service-orders")).param("paymentStatus", "PAID"))
                    .andExpect(jsonPath("$.content[0].id").value(orderId));
            updateOrder(orderId, admin, ",\"discountAmount\":1")
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.message").value("O total da OS não pode ficar abaixo do valor já pago. Estorne um pagamento antes."));
            removeItem(orderId, itemIdOfType(orderId, "PART"), admin)
                    .andExpect(status().isBadRequest());
            reject(orderId, admin, "{}").andExpect(status().isOk())
                    .andExpect(jsonPath("$.paymentStatus").value("PAID"));
            assertThat(stockOf(oil)).isEqualTo(8);
        }

        @Test
        void shouldAllowResponsibleChecklistAndSnapshotCommission() throws Exception {
            mechanic.setCommissionPercent(new BigDecimal("12.50"));
            userRepository.save(mechanic);
            String fields = ",\"responsibleId\":" + mechanic.getId()
                    + ",\"expectedDeliveryAt\":\"2026-12-27T15:00:00\",\"warrantyDays\":30,\"warrantyTerms\":\"Motor\",\"accessories\":\"Capacete\"";
            updateOrder(orderId, admin, fields + ",\"reportedProblem\":\"Ruido\",\"fuelLevel\":\"HALF\"")
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.reportedProblem").value("Ruido"))
                    .andExpect(jsonPath("$.fuelLevel").value("HALF"))
                    .andExpect(jsonPath("$.warrantyDays").value(30));
            updateOrder(orderId, mechanic, fields + ",\"reportedProblem\":\"Ruido no motor\",\"fuelLevel\":\"QUARTER\"")
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.fuelLevel").value("QUARTER"));
            updateOrder(orderId, mechanic, fields.replace("30,", "60,"))
                    .andExpect(status().isForbidden());
            changeStatus(orderId, "IN_PROGRESS", mechanic).andExpect(status().isOk());
            changeStatus(orderId, "COMPLETED", mechanic).andExpect(status().isOk());
            ServiceOrder completed = serviceOrderRepository.findById(orderId).orElseThrow();
            assertThat(completed.isCommissionSnapshotted()).isTrue();
            assertThat(completed.getCommissionPercent()).isEqualByComparingTo("12.50");
        }

        @Test
        @DisplayName("deve remover servico diretamente")
        void shouldRemoveServiceDirectly() throws Exception {
            Long serviceItemId = itemIdOfType(orderId, "SERVICE");

            removeItem(orderId, serviceItemId, admin)
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.status").value("OPEN"))
                    .andExpect(jsonPath("$.approvedAt").isNotEmpty())
                    .andExpect(jsonPath("$.items", hasSize(1)));

            assertThat(stockOf(oil)).isEqualTo(8);
            assertThat(stockMovementRepository.count()).isEqualTo(1);
        }

        @Test
        @DisplayName("deve remover peca aprovada e devolver estoque uma vez")
        void shouldRestoreOnceWhenRemovingPart() throws Exception {
            Long partItemId = itemIdOfType(orderId, "PART");

            removeItem(orderId, partItemId, admin)
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.status").value("OPEN"));

            assertThat(stockOf(oil)).isEqualTo(10);
            assertThat(stockMovementRepository.count()).isEqualTo(2);
        }

        @Test
        @DisplayName("deve aumentar desconto sem nova aprovacao")
        void shouldIncreaseDiscountDirectly() throws Exception {
            updateOrder(orderId, admin, ",\"discountAmount\":10.00")
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.status").value("OPEN"))
                    .andExpect(jsonPath("$.approvedAt").isNotEmpty())
                    .andExpect(jsonPath("$.totalAmount").value(160.00));

            updateOrder(orderId, operator, ",\"discountAmount\":15.00").andExpect(status().isOk());
            updateOrder(orderId, operator, ",\"discountAmount\":5.00").andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.message").value("Não é possível reduzir o desconto de uma OS aprovada. Inclua um aditivo."));
            updateOrder(orderId, mechanic, ",\"discountAmount\":20.00").andExpect(status().isForbidden());
            assertThat(stockOf(oil)).isEqualTo(8);
        }

        @Test
        @DisplayName("deve impedir troca do cliente ou veiculo aprovado")
        void shouldForbidClientOrVehicleChange() throws Exception {
            Client other = clientRepository.save(Client.builder().name("Outro").build());
            Vehicle otherVehicle = vehicleRepository.save(Vehicle.builder()
                    .client(other).licensePlate("XYZ9876").brand("Honda").model("Biz").build());

            mockMvc.perform(put("/service-orders/" + orderId)
                    .header("Authorization", bearer(admin))
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("{\"clientId\":" + other.getId() + ",\"vehicleId\":" + otherVehicle.getId() + "}"))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.message").value("Não é possível trocar o cliente ou o veículo de uma OS aprovada. Cancele a OS e abra outra."));

            assertThat(stockOf(oil)).isEqualTo(8);
        }

        @Test
        @DisplayName("não deve voltar ao orçamento ao mudar só observações, quilometragem e responsável")
        void shouldKeepApprovalWhenOnlyNotesMileageAndResponsibleChange() throws Exception {
            updateOrder(orderId, admin,
                    ",\"notes\":\"Cliente pediu pressa\",\"entryMileage\":3000,\"responsibleId\":" + mechanic.getId())
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.status").value("OPEN"))
                    .andExpect(jsonPath("$.notes").value("Cliente pediu pressa"))
                    .andExpect(jsonPath("$.entryMileage").value(3000))
                    .andExpect(jsonPath("$.responsibleId").value(mechanic.getId()))
                    .andExpect(jsonPath("$.approvedAt").isNotEmpty())
                    .andExpect(jsonPath("$.approvedByUserId").value(operator.getId()))
                    .andExpect(jsonPath("$.approvedTotal").value(170.00));

            assertThat(stockOf(oil)).isEqualTo(8);
            assertThat(stockMovementRepository.count()).isEqualTo(1);
        }

        @Test
        @DisplayName("deve manter a OS em andamento ao atualizar só as observações")
        void shouldKeepInProgressWhenUpdatingNotes() throws Exception {
            changeStatus(orderId, "IN_PROGRESS", admin).andExpect(status().isOk());

            updateOrder(orderId, admin, ",\"notes\":\"Peça chegou\"")
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.status").value("IN_PROGRESS"))
                    .andExpect(jsonPath("$.approvedAt").isNotEmpty());
        }

        @Test
        @DisplayName("deve aprovar aditivo mantendo status")
        void shouldApproveAddendumWithoutChangingStatus() throws Exception {
            changeStatus(orderId, "IN_PROGRESS", admin).andExpect(status().isOk());

            addItem(orderId, serviceJson(), admin)
                    .andExpect(status().isCreated())
                    .andExpect(jsonPath("$.status").value("IN_PROGRESS"));
            changeStatus(orderId, "COMPLETED", admin).andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.message").value("Há itens aguardando aprovação do cliente. Aprove ou recuse o aditivo antes de concluir."));
            approve(orderId, admin)
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.status").value("IN_PROGRESS"))
                    .andExpect(jsonPath("$.approvedTotal").value(250.00));

            assertThat(stockOf(oil)).isEqualTo(8);
        }

        @Test
        @DisplayName("deve registrar a decisao do aditivo no historico")
        void shouldKeepHistoryAndAllowReapproval() throws Exception {
            addItem(orderId, partJson(filter, 2), admin).andExpect(status().isCreated());

            approve(orderId, admin)
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.status").value("OPEN"))
                    .andExpect(jsonPath("$.approvedByUserId").value(operator.getId()))
                    .andExpect(jsonPath("$.approvedTotal").value(198.00));

            assertThat(stockOf(oil)).isEqualTo(8);
            assertThat(stockOf(filter)).isEqualTo(3);
            assertThat(stockMovementRepository.findAll()).anySatisfy(movement -> {
                assertThat(movement.getReason()).isEqualTo("Saída automática - OS #" + orderId + " aditivo aprovado");
                assertThat(movement.getQuantity()).isEqualTo(2);
                assertThat(movement.getType()).isEqualTo(MovementType.OUT);
            });
            assertThat(auditEvents.findAll()).anyMatch(event -> event.getEvent().equals("ADDENDUM_APPROVED"));
            decisions(orderId, admin)
                    .andExpect(jsonPath("$", hasSize(2)))
                    .andExpect(jsonPath("$[0].scope").value("ORDER"))
                    .andExpect(jsonPath("$[1].scope").value("ADDENDUM"))
                    .andExpect(jsonPath("$[0].decision").value("APPROVED"))
                    .andExpect(jsonPath("$[0].decidedByUserId").value(operator.getId()))
                    .andExpect(jsonPath("$[0].totalAmount").value(170.00))
                    .andExpect(jsonPath("$[1].decision").value("APPROVED"))
                    .andExpect(jsonPath("$[1].decidedByUserId").value(admin.getId()))
                    .andExpect(jsonPath("$[1].totalAmount").value(198.00));
        }

        @Test
        @DisplayName("deve manter aditivo pendente quando faltar estoque")
        void shouldFailReapprovalWithoutStock() throws Exception {
            addItem(orderId, partJson(oil, 1), admin).andExpect(status().isCreated());
            addItem(orderId, partJson(filter, 6), admin).andExpect(status().isCreated());
            approve(orderId, admin).andExpect(status().isBadRequest());

            assertThat(stockOf(oil)).isEqualTo(8);
            assertThat(stockOf(filter)).isEqualTo(5);
            getOrder(orderId, admin).andExpect(jsonPath("$.status").value("OPEN"));
            assertThat(serviceOrderDecisionRepository.count()).isEqualTo(1);
        }

        @Test
        @DisplayName("deve permitir itens pendentes ao mecanico responsavel")
        void shouldAllowResponsibleMechanicToChangeItems() throws Exception {
            setResponsible(orderId, mechanic);

            addItem(orderId, serviceJson(), mechanic)
                    .andExpect(status().isCreated())
                    .andExpect(jsonPath("$.status").value("OPEN"))
                    .andExpect(jsonPath("$.approvedAt").isNotEmpty());
            assertThat(stockOf(oil)).isEqualTo(8);

            approve(orderId, mechanic).andExpect(status().isForbidden());
            approve(orderId, operator).andExpect(status().isOk());
            removeItem(orderId, itemIdOfType(orderId, "SERVICE"), mechanic)
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.status").value("OPEN"));
        }

        @Test
        @DisplayName("deve bloquear decisao do aditivo pelo mecanico")
        void shouldForbidMechanicAddendumDecision() throws Exception {
            setResponsible(orderId, mechanic);
            addItem(orderId, serviceJson(), mechanic).andExpect(status().isCreated());

            approve(orderId, mechanic).andExpect(status().isForbidden());
            reject(orderId, mechanic, "{}").andExpect(status().isForbidden());

            getOrder(orderId, admin).andExpect(jsonPath("$.status").value("OPEN"));
        }

        @Test
        @DisplayName("deve recusar aditivo mantendo aprovacao original")
        void shouldRejectAddendum() throws Exception {
            addItem(orderId, serviceJson(), admin).andExpect(status().isCreated());

            reject(orderId, operator, "{\"reason\":\"Valor novo não aceito\"}")
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.status").value("OPEN"))
                    .andExpect(jsonPath("$.hasPendingAddendum").value(false))
                    .andExpect(jsonPath("$.totalAmount").value(170.00));

            assertThat(stockOf(oil)).isEqualTo(8);
            assertThat(auditEvents.findAll()).anyMatch(event -> event.getEvent().equals("ADDENDUM_REJECTED"));
            decisions(orderId, admin)
                    .andExpect(jsonPath("$", hasSize(2)))
                    .andExpect(jsonPath("$[0].decision").value("APPROVED"))
                    .andExpect(jsonPath("$[1].scope").value("ADDENDUM"))
                    .andExpect(jsonPath("$[1].decision").value("REJECTED"))
                    .andExpect(jsonPath("$[1].totalAmount").value(250.00));
        }

        @Test
        void shouldKeepMechanicPartPriceAndHideCostsForAddendum() throws Exception {
            setResponsible(orderId, mechanic);
            addItem(orderId, partJson(filter, 1), mechanic)
                    .andExpect(status().isCreated())
                    .andExpect(jsonPath("$.pendingAddendumTotal").value(filter.getSalePrice().doubleValue()))
                    .andExpect(jsonPath("$.items[2].pendingApproval").value(true))
                    .andExpect(jsonPath("$.items[2].unitCost").value(nullValue()))
                    .andExpect(jsonPath("$.marginAmount").value(nullValue()));
        }

        @Test
        void shouldRollbackAddendumRejectionIfDiscountWouldExceedRemainingSubtotal() throws Exception {
            addItem(orderId, serviceJson(), admin).andExpect(status().isCreated());
            updateOrder(orderId, admin, ",\"discountAmount\":200").andExpect(status().isOk());
            reject(orderId, admin, "{}").andExpect(status().isBadRequest());
            getOrder(orderId, admin)
                    .andExpect(jsonPath("$.hasPendingAddendum").value(true))
                    .andExpect(jsonPath("$.totalAmount").value(50));
            assertThat(serviceOrderDecisionRepository.count()).isEqualTo(1);
            assertThat(stockOf(oil)).isEqualTo(8);
        }

        @Test
        void shouldRemovePendingPartWithoutStockMovement() throws Exception {
            var response = addItem(orderId, partJson(filter, 2), admin)
                    .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
            var items = objectMapper.readTree(response).get("items");
            Long pendingId = null;
            for (var item : items) {
                if (item.get("pendingApproval").asBoolean()) {
                    pendingId = item.get("id").asLong();
                }
            }
            assertThat(pendingId).isNotNull();
            removeItem(orderId, pendingId, admin)
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.hasPendingAddendum").value(false))
                    .andExpect(jsonPath("$.pendingAddendumTotal").value(0));
            assertThat(stockOf(filter)).isEqualTo(5);
            assertThat(stockOf(oil)).isEqualTo(8);
            assertThat(stockMovementRepository.count()).isEqualTo(1);
            assertThat(auditEvents.findAll()).anyMatch(event -> event.getEvent().equals("SERVICE_ORDER_ITEM_REMOVED"));
        }

        @Test
        void shouldDecideAddendumWhileWaitingForParts() throws Exception {
            addItem(orderId, partJson(filter, 1), operator).andExpect(status().isCreated());
            changeStatus(orderId, "IN_PROGRESS", admin).andExpect(status().isOk());
            changeStatus(orderId, "WAITING_PARTS", admin).andExpect(status().isOk());
            approve(orderId, operator).andExpect(status().isOk())
                    .andExpect(jsonPath("$.status").value("WAITING_PARTS"))
                    .andExpect(jsonPath("$.hasPendingAddendum").value(false));
            assertThat(stockOf(filter)).isEqualTo(4);
        }

        @ParameterizedTest
        @EnumSource(value = ServiceOrderStatus.class, names = { "COMPLETED", "CANCELLED" })
        @DisplayName("não deve voltar ao orçamento uma OS concluída ou cancelada")
        void shouldKeepFinalOrdersLocked(ServiceOrderStatus status) throws Exception {
            ServiceOrder order = serviceOrderRepository.findById(orderId).orElseThrow();
            order.setStatus(status);
            serviceOrderRepository.save(order);

            addItem(orderId, serviceJson(), admin).andExpect(status().isBadRequest());
            updateOrder(orderId, admin, ",\"discountAmount\":10.00").andExpect(status().isBadRequest());

            getOrder(orderId, admin)
                    .andExpect(jsonPath("$.status").value(status.name()))
                    .andExpect(jsonPath("$.approvedAt").isNotEmpty());
        }

        @Test
        @DisplayName("não deve voltar ao orçamento uma OS aguardando peças")
        void shouldKeepWaitingPartsLocked() throws Exception {
            changeStatus(orderId, "IN_PROGRESS", admin).andExpect(status().isOk());
            changeStatus(orderId, "WAITING_PARTS", admin).andExpect(status().isOk());

            addItem(orderId, serviceJson(), admin).andExpect(status().isBadRequest());
            removeItem(orderId, itemIdOfType(orderId, "SERVICE"), admin).andExpect(status().isBadRequest());
            updateOrder(orderId, admin, ",\"discountAmount\":10.00").andExpect(status().isBadRequest());

            getOrder(orderId, admin).andExpect(jsonPath("$.status").value("WAITING_PARTS"));
            assertThat(stockOf(oil)).isEqualTo(8);
        }

        @Test
        @DisplayName("deve rejeitar desconto acima do subtotal")
        void shouldRollbackWhenDiscountIsInvalid() throws Exception {
            updateOrder(orderId, admin, ",\"discountAmount\":9999.00").andExpect(status().isBadRequest());

            getOrder(orderId, admin)
                    .andExpect(jsonPath("$.status").value("OPEN"))
                    .andExpect(jsonPath("$.approvedAt").isNotEmpty());
            assertThat(stockOf(oil)).isEqualTo(8);
            assertThat(stockMovementRepository.count()).isEqualTo(1);
        }

        @Test
        @DisplayName("deve rejeitar item invalido mantendo aprovacao")
        void shouldRollbackWhenNewItemIsInvalid() throws Exception {
            filter.setActive(false);
            productRepository.save(filter);

            addItem(orderId, partJson(filter, 1), admin)
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.message").value("Produto inativo"));

            getOrder(orderId, admin)
                    .andExpect(jsonPath("$.status").value("OPEN"))
                    .andExpect(jsonPath("$.approvedAt").isNotEmpty());
            assertThat(stockOf(oil)).isEqualTo(8);
            assertThat(stockMovementRepository.count()).isEqualTo(1);
        }
    }

    @Nested
    @DisplayName("OS sem registro de aprovação")
    class LegacyOrders {

        @Test
        @DisplayName("deve continuar baixando o estoque do item e sem voltar ao orçamento")
        void shouldKeepTakingStockOfNewItems() throws Exception {
            Long orderId = saveOrder(ServiceOrderStatus.OPEN);

            addItem(orderId, partJson(oil, 3), admin)
                    .andExpect(status().isCreated())
                    .andExpect(jsonPath("$.status").value("OPEN"))
                    .andExpect(jsonPath("$.approvedAt").value(nullValue()));

            assertThat(stockOf(oil)).isEqualTo(7);
        }

        @Test
        @DisplayName("deve continuar devolvendo só o estoque do item removido")
        void shouldKeepRestoringRemovedItem() throws Exception {
            Long orderId = saveOrder(ServiceOrderStatus.IN_PROGRESS);
            addItem(orderId, partJson(oil, 3), admin).andExpect(status().isCreated());
            addItem(orderId, partJson(filter, 2), admin).andExpect(status().isCreated());

            removeItem(orderId, itemIdOfType(orderId, "PART"), admin)
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.status").value("IN_PROGRESS"));

            assertThat(stockOf(oil)).isEqualTo(10);
            assertThat(stockOf(filter)).isEqualTo(3);
        }

        @Test
        @DisplayName("não deve voltar ao orçamento ao mudar o desconto")
        void shouldUpdateDiscountWithoutReturningToQuote() throws Exception {
            Long orderId = saveOrder(ServiceOrderStatus.OPEN);
            addItem(orderId, serviceJson(), admin).andExpect(status().isCreated());

            updateOrder(orderId, admin, ",\"discountAmount\":10.00")
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.status").value("OPEN"))
                    .andExpect(jsonPath("$.totalAmount").value(70.00))
                    .andExpect(jsonPath("$.approvedAt").value(nullValue()));
        }

        @Test
        @DisplayName("deve seguir normalmente para andamento, conclusão e cancelamento")
        void shouldFollowTheUsualFlow() throws Exception {
            Long openOrder = saveOrder(ServiceOrderStatus.OPEN);
            addItem(openOrder, partJson(oil, 2), admin).andExpect(status().isCreated());

            changeStatus(openOrder, "IN_PROGRESS", admin).andExpect(status().isOk());
            changeStatus(openOrder, "CANCELLED", admin).andExpect(status().isOk());

            assertThat(stockOf(oil)).isEqualTo(10);
        }

        @Test
        @DisplayName("deve mostrar os dados de aprovação vazios e o histórico vazio")
        void shouldShowNoApprovalData() throws Exception {
            Long orderId = saveOrder(ServiceOrderStatus.COMPLETED);

            getOrder(orderId, admin)
                    .andExpect(jsonPath("$.approvedAt").value(nullValue()))
                    .andExpect(jsonPath("$.approvedByUserId").value(nullValue()))
                    .andExpect(jsonPath("$.approvedByUserName").value(nullValue()))
                    .andExpect(jsonPath("$.approvedTotal").value(nullValue()));
            decisions(orderId, admin).andExpect(jsonPath("$", hasSize(0)));
        }
    }

    @Nested
    @DisplayName("GET /service-orders/{id}/decisions")
    class Decisions {

        @Test
        @DisplayName("deve deixar qualquer usuário autenticado ler o histórico, inclusive o mecânico")
        void shouldAllowEveryRoleToRead() throws Exception {
            Long orderId = quoteWith(serviceJson());
            approve(orderId, operator).andExpect(status().isOk());

            for (User user : new User[] { admin, operator, mechanic }) {
                decisions(orderId, user)
                        .andExpect(status().isOk())
                        .andExpect(jsonPath("$", hasSize(1)));
            }
        }

        @Test
        @DisplayName("deve responder 404 quando a OS não existe e 401 sem autenticação")
        void shouldReturnNotFoundAndUnauthorized() throws Exception {
            decisions(99999L, admin).andExpect(status().isNotFound());
            mockMvc.perform(get("/service-orders/1/decisions")).andExpect(status().isUnauthorized());
        }

        @Test
        @DisplayName("não deve misturar as decisões de ordens diferentes")
        void shouldKeepDecisionsPerOrder() throws Exception {
            Long first = quoteWith(serviceJson());
            Long second = quoteWith(serviceJson());
            approve(first, admin).andExpect(status().isOk());
            reject(second, operator, "{}").andExpect(status().isOk());

            decisions(first, admin)
                    .andExpect(jsonPath("$", hasSize(1)))
                    .andExpect(jsonPath("$[0].decision").value("APPROVED"));
            decisions(second, admin)
                    .andExpect(jsonPath("$", hasSize(1)))
                    .andExpect(jsonPath("$[0].decision").value("REJECTED"));
        }
    }

    @Nested
    @DisplayName("listagem e contagem por status")
    class Listing {

        @Test
        @DisplayName("deve filtrar a lista e contar por orçamento e recusada")
        void shouldFilterAndCountByNewStatuses() throws Exception {
            Long quote = quoteWith(serviceJson());
            Long rejected = quoteWith(serviceJson());
            Long approved = quoteWith(serviceJson());
            reject(rejected, admin, "{}").andExpect(status().isOk());
            approve(approved, admin).andExpect(status().isOk());

            mockMvc.perform(authorized(get("/service-orders")).param("status", "QUOTE"))
                    .andExpect(jsonPath("$.totalElements").value(1))
                    .andExpect(jsonPath("$.content[0].id").value(quote));
            mockMvc.perform(authorized(get("/service-orders")).param("status", "REJECTED"))
                    .andExpect(jsonPath("$.totalElements").value(1))
                    .andExpect(jsonPath("$.content[0].id").value(rejected));
            mockMvc.perform(authorized(get("/service-orders")).param("status", "OPEN"))
                    .andExpect(jsonPath("$.totalElements").value(1))
                    .andExpect(jsonPath("$.content[0].id").value(approved))
                    .andExpect(jsonPath("$.content[0].approvedByUserId").value(admin.getId()));
            for (String status : new String[] { "QUOTE", "REJECTED", "OPEN" }) {
                mockMvc.perform(authorized(get("/service-orders/count")).param("status", status))
                        .andExpect(status().isOk())
                        .andExpect(jsonPath("$.count").value(1));
            }
            mockMvc.perform(authorized(get("/service-orders/count")).param("status", "CANCELLED"))
                    .andExpect(jsonPath("$.count").value(0));
        }

        @Test
        @DisplayName("deve combinar o filtro de orçamento com a busca e o responsável")
        void shouldCombineQuoteFilterWithOtherFilters() throws Exception {
            Long quote = quoteWith(serviceJson());
            setResponsible(quote, mechanic);
            quoteWith(serviceJson());

            mockMvc.perform(authorized(get("/service-orders"))
                    .param("status", "QUOTE")
                    .param("search", "abc")
                    .param("responsibleId", mechanic.getId().toString()))
                    .andExpect(jsonPath("$.totalElements").value(1))
                    .andExpect(jsonPath("$.content[0].id").value(quote));
        }

        @Test
        @DisplayName("deve devolver os dados de aprovação também no histórico do veículo")
        void shouldExposeApprovalOnVehicleHistory() throws Exception {
            Long orderId = quoteWith(serviceJson());
            approve(orderId, operator).andExpect(status().isOk());

            mockMvc.perform(authorized(get("/service-orders/vehicle/" + vehicle.getId())))
                    .andExpect(jsonPath("$.content[0].approvedByUserName").value("operator@test.com"))
                    .andExpect(jsonPath("$.content[0].approvedTotal").value(80.00));
        }
    }

    private Product saveProduct(String name, int stock, String cost) {
        return productRepository.save(Product.builder()
                .name(name)
                .costPrice(new BigDecimal(cost))
                .salePrice(new BigDecimal("45.00"))
                .stockQuantity(stock)
                .build());
    }

    private int stockOf(Product product) {
        return productRepository.findById(product.getId()).orElseThrow().getStockQuantity();
    }

    private Long saveOrder(ServiceOrderStatus status) {
        return serviceOrderRepository.save(ServiceOrder.builder()
                .client(client)
                .vehicle(vehicle)
                .user(admin)
                .status(status)
                .build()).getId();
    }

    private void setResponsible(Long orderId, User responsible) {
        ServiceOrder order = serviceOrderRepository.findById(orderId).orElseThrow();
        order.setResponsible(responsible);
        serviceOrderRepository.save(order);
    }

    private String partJson(Product product, int quantity) {
        return "{\"type\":\"PART\",\"productId\":" + product.getId() + ",\"description\":\"" + product.getName()
                + "\",\"quantity\":" + quantity + ",\"unitPrice\":" + (product == oil ? "45.00" : "14.00") + "}";
    }

    private String serviceJson() {
        return "{\"type\":\"SERVICE\",\"description\":\"Troca de óleo\",\"quantity\":1,\"unitPrice\":80.00}";
    }

    private String itemsJson(String... items) {
        return "\"items\":[" + String.join(",", items) + "]";
    }

    private Long quoteWith(String... items) throws Exception {
        String extra = items.length == 0 ? "" : "," + itemsJson(items);
        String body = createOrder(admin, extra).andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        return objectMapper.readTree(body).get("id").asLong();
    }

    private ResultActions createOrder(User user, String extra) throws Exception {
        return mockMvc.perform(post("/service-orders")
                .header("Authorization", bearer(user))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"clientId\":" + client.getId() + ",\"vehicleId\":" + vehicle.getId() + extra + "}"));
    }

    private ResultActions updateOrder(Long orderId, User user, String extra) throws Exception {
        return mockMvc.perform(put("/service-orders/" + orderId)
                .header("Authorization", bearer(user))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"clientId\":" + client.getId() + ",\"vehicleId\":" + vehicle.getId() + extra + "}"));
    }

    private ResultActions approve(Long orderId, User user) throws Exception {
        return mockMvc.perform(post("/service-orders/" + orderId + "/approval")
                .header("Authorization", bearer(user)));
    }

    private ResultActions reject(Long orderId, User user, String body) throws Exception {
        return mockMvc.perform(post("/service-orders/" + orderId + "/rejection")
                .header("Authorization", bearer(user))
                .contentType(MediaType.APPLICATION_JSON)
                .content(body));
    }

    private ResultActions decisions(Long orderId, User user) throws Exception {
        return mockMvc.perform(get("/service-orders/" + orderId + "/decisions")
                .header("Authorization", bearer(user)));
    }

    private ResultActions getOrder(Long orderId, User user) throws Exception {
        return mockMvc.perform(get("/service-orders/" + orderId).header("Authorization", bearer(user)));
    }

    private ResultActions addItem(Long orderId, String itemJson, User user) throws Exception {
        return mockMvc.perform(post("/service-orders/" + orderId + "/items")
                .header("Authorization", bearer(user))
                .contentType(MediaType.APPLICATION_JSON)
                .content(itemJson));
    }

    private ResultActions removeItem(Long orderId, Long itemId, User user) throws Exception {
        return mockMvc.perform(delete("/service-orders/" + orderId + "/items/" + itemId)
                .header("Authorization", bearer(user)));
    }

    private ResultActions changeStatus(Long orderId, String target, User user) throws Exception {
        return mockMvc.perform(patch("/service-orders/" + orderId + "/status")
                .header("Authorization", bearer(user))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"status\":\"" + target + "\"}"));
    }

    private Long itemIdOfType(Long orderId, String type) throws Exception {
        String body = getOrder(orderId, admin).andReturn().getResponse().getContentAsString();
        for (var item : objectMapper.readTree(body).get("items")) {
            if (type.equals(item.get("type").asText())) {
                return item.get("id").asLong();
            }
        }
        throw new IllegalStateException("No item of type " + type);
    }
}
