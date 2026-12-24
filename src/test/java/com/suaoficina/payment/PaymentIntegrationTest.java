package com.suaoficina.payment;

import com.suaoficina.IntegrationTest;
import com.suaoficina.client.Client;
import com.suaoficina.serviceorder.ServiceOrder;
import com.suaoficina.serviceorder.ServiceOrderStatus;
import com.suaoficina.user.Role;
import com.suaoficina.user.User;
import com.suaoficina.vehicle.Vehicle;
import jakarta.persistence.EntityManagerFactory;
import org.hibernate.SessionFactory;
import org.hibernate.stat.Statistics;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@org.junit.jupiter.api.extension.ExtendWith(org.springframework.boot.test.system.OutputCaptureExtension.class)
public class PaymentIntegrationTest extends IntegrationTest {

    @Autowired
    private EntityManagerFactory entityManagerFactory;

    @Autowired
    private org.springframework.jdbc.core.JdbcTemplate jdbcTemplate;

    private Client client;
    private Vehicle vehicle;
    private User operator;
    private User otherOperator;

    @BeforeEach
    void setUp() {
        operator = createUser("operator@test.com", Role.OPERADOR);
        operator.setCanReversePayments(true);
        userRepository.save(operator);
        otherOperator = createUser("other-operator@test.com", Role.OPERADOR);
        client = clientRepository.save(Client.builder().name("Cliente").build());
        vehicle = vehicleRepository.save(Vehicle.builder()
                .client(client)
                .licensePlate("ABC1234")
                .brand("Honda")
                .model("CG 160")
                .build());
    }

    @Nested
    @DisplayName("POST /service-orders/{id}/payments")
    class Register {

        @Test
        void shouldReplayAndRejectConflictingIdempotencyKey(org.springframework.boot.test.system.CapturedOutput output) throws Exception {
            Long orderId = saveOrder(ServiceOrderStatus.COMPLETED, "100.00");
            String body = "{\"amount\":100.00,\"method\":\"PIX\"}";
            Long id = paymentId(postKeyedPayment(orderId, body, "key_1"));
            postKeyedPayment(orderId, body, "key_1")
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.id").value(id));
            postKeyedPayment(orderId, "{\"amount\":99.00,\"method\":\"PIX\"}", "key_1")
                    .andExpect(status().isConflict())
                    .andExpect(jsonPath("$.message").value("Chave de idempotência já usada com outros dados"));
            postKeyedPayment(orderId, "{\"amount\":100.00,\"method\":\"CREDIT_CARD\"}", "key_1")
                    .andExpect(status().isConflict());
            postKeyedPayment(orderId, "{\"amount\":100.00,\"method\":\"PIX\",\"paidAt\":\"2000-01-01T00:00:00\"}", "key_1")
                    .andExpect(status().isConflict());
            assertThat(paymentRepository.count()).isEqualTo(1);
            reverse(orderId, id, "private-reversal-reason", admin).andExpect(status().isOk());
            postKeyedPayment(orderId, body, "key_1")
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.reversed").value(true));
            var auditLines = output.getAll().lines().filter(line -> line.contains("event=PAYMENT_")).toList();
            assertThat(auditLines).anyMatch(line -> line.contains("event=PAYMENT_REGISTERED actor=" + admin.getId()))
                    .anyMatch(line -> line.contains("event=PAYMENT_IDEMPOTENT_REPLAY actor=" + admin.getId()))
                    .anyMatch(line -> line.contains("event=PAYMENT_REVERSED actor=" + admin.getId()));
            assertThat(auditLines).allSatisfy(line -> assertThat(line)
                    .doesNotContain("admin@test.com", PASSWORD, "private-reversal-reason", "key_1"));
        }

        @Test
        void shouldRejectInvalidKeyAndDateBeforeOrder() throws Exception {
            Long orderId = saveOrder(ServiceOrderStatus.COMPLETED, "100.00");
            String body = "{\"amount\":10.00,\"method\":\"PIX\"}";
            for (String key : List.of("", "bad key", "a".repeat(65))) {
                postKeyedPayment(orderId, body, key)
                        .andExpect(status().isBadRequest())
                        .andExpect(jsonPath("$.message").value("Chave de idempotência inválida"));
            }
            postPayment(orderId, "{\"amount\":10.00,\"method\":\"PIX\",\"paidAt\":\"2000-01-01T00:00:00\"}", admin)
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.message").value("A data do pagamento não pode ser anterior à criação da ordem de serviço"));
            assertThat(paymentRepository.count()).isZero();
        }

        private ResultActions postKeyedPayment(Long orderId, String body, String key) throws Exception {
            return mockMvc.perform(authorized(post("/service-orders/" + orderId + "/payments"))
                    .header("Idempotency-Key", key)
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(body));
        }


        @Test
        @DisplayName("deve registrar o pagamento parcial e depois o restante até quitar a OS")
        void shouldRegisterPartialThenFullPayment() throws Exception {
            Long orderId = saveOrder(ServiceOrderStatus.COMPLETED, "100.00");
            getOrder(orderId, admin)
                    .andExpect(jsonPath("$.paymentStatus").value("UNPAID"))
                    .andExpect(jsonPath("$.paidAmount").value(0))
                    .andExpect(jsonPath("$.remainingAmount").value(100.00));

            pay(orderId, "40.00", "PIX", operator)
                    .andExpect(status().isCreated())
                    .andExpect(jsonPath("$.amount").value(40.00))
                    .andExpect(jsonPath("$.method").value("PIX"))
                    .andExpect(jsonPath("$.userId").value(operator.getId()))
                    .andExpect(jsonPath("$.serviceOrderId").value(orderId))
                    .andExpect(jsonPath("$.paidAt").isNotEmpty())
                    .andExpect(jsonPath("$.reversed").value(false))
                    .andExpect(jsonPath("$.reversedAt").value(nullValue()));
            getOrder(orderId, admin)
                    .andExpect(jsonPath("$.paymentStatus").value("PARTIAL"))
                    .andExpect(jsonPath("$.paidAmount").value(40.00))
                    .andExpect(jsonPath("$.remainingAmount").value(60.00));

            pay(orderId, "60.00", "CASH", admin).andExpect(status().isCreated());
            getOrder(orderId, admin)
                    .andExpect(jsonPath("$.paymentStatus").value("PAID"))
                    .andExpect(jsonPath("$.paidAmount").value(100.00))
                    .andExpect(jsonPath("$.remainingAmount").value(0.00));
        }

        @Test
        @DisplayName("deve usar a data informada e aceitar as três formas de pagamento")
        void shouldUseInformedDateAndAcceptAllMethods() throws Exception {
            Long orderId = saveOrder(ServiceOrderStatus.COMPLETED, "100.00");

            com.suaoficina.shared.Backdating.createdAt(jdbcTemplate, "service_orders", orderId, LocalDateTime.of(2026, 1, 1, 0, 0));
            postPayment(orderId, "{\"amount\":10.00,\"method\":\"CREDIT_CARD\",\"paidAt\":\"2026-01-05T10:30:00\"}", admin)
                    .andExpect(status().isCreated())
                    .andExpect(jsonPath("$.paidAt").value("2026-01-05T10:30:00"))
                    .andExpect(jsonPath("$.method").value("CREDIT_CARD"));
            pay(orderId, "10.00", "CASH", admin).andExpect(status().isCreated());
            pay(orderId, "10.00", "PIX", admin).andExpect(status().isCreated());
        }

        @Test
        @DisplayName("não deve aceitar pagamento maior que o total")
        void shouldRejectOverpayment() throws Exception {
            Long orderId = saveOrder(ServiceOrderStatus.COMPLETED, "100.00");

            pay(orderId, "100.01", "CASH", admin)
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.message")
                            .value("Pagamento (R$ 100.01) não pode ser maior que o valor restante da OS (R$ 100.00)"));
            assertThat(paymentRepository.count()).isZero();
        }

        @Test
        @DisplayName("não deve aceitar pagamento que, somado aos anteriores, passe do total")
        void shouldRejectPaymentThatExceedsTotalTogetherWithPrevious() throws Exception {
            Long orderId = saveOrder(ServiceOrderStatus.COMPLETED, "100.00");
            pay(orderId, "70.00", "CASH", admin).andExpect(status().isCreated());

            pay(orderId, "30.01", "CASH", admin).andExpect(status().isBadRequest());
            pay(orderId, "30.00", "CASH", admin).andExpect(status().isCreated());
            pay(orderId, "0.01", "CASH", admin).andExpect(status().isBadRequest());
        }

        @Test
        @DisplayName("não deve aceitar pagamento em OS não elegível")
        void shouldRejectPaymentOnIneligibleOrder() throws Exception {
            for (ServiceOrderStatus orderStatus : new ServiceOrderStatus[] { ServiceOrderStatus.QUOTE,
                    ServiceOrderStatus.CANCELLED, ServiceOrderStatus.REJECTED }) {
                Long orderId = saveOrder(orderStatus, "100.00");

                pay(orderId, "10.00", "CASH", admin)
                        .andExpect(status().isBadRequest())
                        .andExpect(jsonPath("$.message").value("Só é possível registrar pagamento em OS aprovada ou concluída"));
            }
            assertThat(paymentRepository.count()).isZero();
        }

        @Test
        @DisplayName("deve bloquear cancelamento com adiantamento e permitir após estorno")
        void shouldBlockCancellationWithAdvance() throws Exception {
            Long orderId = saveOrder(ServiceOrderStatus.OPEN, "100.00");
            Long paymentId = paymentId(pay(orderId, "30.00", "DEBIT_CARD", admin));
            getOrder(orderId, admin).andExpect(jsonPath("$.paymentStatus").value("PARTIAL"));
            mockMvc.perform(authorized(org.springframework.test.web.servlet.request.MockMvcRequestBuilders
                    .patch("/service-orders/{id}/status", orderId))
                    .contentType(MediaType.APPLICATION_JSON).content("{\"status\":\"CANCELLED\"}"))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.message").value("Estorne os pagamentos antes de cancelar a OS."));
            mockMvc.perform(authorized(post("/service-orders/{id}/cancellation-requests", orderId))
                    .contentType(MediaType.APPLICATION_JSON).content("{\"reason\":\"Pedido do cliente\"}"))
                    .andExpect(status().isCreated());
            mockMvc.perform(authorized(post("/service-orders/{id}/cancellation-requests/approval", orderId)))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.message").value("Estorne os pagamentos antes de cancelar a OS."));
            reverse(orderId, paymentId, "Engano", admin).andExpect(status().isOk());
            mockMvc.perform(authorized(org.springframework.test.web.servlet.request.MockMvcRequestBuilders
                    .patch("/service-orders/{id}/status", orderId))
                    .contentType(MediaType.APPLICATION_JSON).content("{\"status\":\"CANCELLED\"}"))
                    .andExpect(status().isOk());
        }

        @Test
        @DisplayName("deve considerar quitada a OS de valor zero e não aceitar pagamento nela")
        void shouldTreatZeroTotalOrderAsPaid() throws Exception {
            Long orderId = saveOrder(ServiceOrderStatus.COMPLETED, "0.00");

            getOrder(orderId, admin)
                    .andExpect(jsonPath("$.paymentStatus").value("PAID"))
                    .andExpect(jsonPath("$.paidAmount").value(0))
                    .andExpect(jsonPath("$.remainingAmount").value(0.00));
            pay(orderId, "0.01", "CASH", admin).andExpect(status().isBadRequest());
        }

        @Test
        @DisplayName("deve recusar valor zero, negativo ou com mais de duas casas")
        void shouldRejectInvalidAmounts() throws Exception {
            Long orderId = saveOrder(ServiceOrderStatus.COMPLETED, "100.00");

            pay(orderId, "0", "CASH", admin)
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.errors.amount").value("Valor deve ser maior que zero"));
            pay(orderId, "-1.00", "CASH", admin).andExpect(status().isBadRequest());
            pay(orderId, "10.005", "CASH", admin)
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.errors.amount").value("Valor deve ter no máximo 2 casas decimais"));
        }

        @Test
        @DisplayName("deve recusar forma de pagamento ausente ou desconhecida e data futura")
        void shouldRejectInvalidMethodAndFutureDate() throws Exception {
            Long orderId = saveOrder(ServiceOrderStatus.COMPLETED, "100.00");

            postPayment(orderId, "{\"amount\":10.00}", admin)
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.errors.method").value("Forma de pagamento é obrigatória"));
            postPayment(orderId, "{\"amount\":10.00,\"method\":\"CHEQUE\"}", admin).andExpect(status().isBadRequest());
            postPayment(orderId, "{\"amount\":10.00,\"method\":\"PIX\",\"paidAt\":\""
                    + LocalDateTime.now().plusDays(1) + "\"}", admin)
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.errors.paidAt").value("A data do pagamento não pode ser futura"));
        }

        @Test
        @DisplayName("deve responder 404 quando a OS não existe")
        void shouldReturnNotFoundForUnknownOrder() throws Exception {
            pay(999L, "10.00", "CASH", admin).andExpect(status().isNotFound());
        }

        @Test
        @DisplayName("deve recusar quem não está autenticado")
        void shouldRejectAnonymous() throws Exception {
            Long orderId = saveOrder(ServiceOrderStatus.COMPLETED, "100.00");

            mockMvc.perform(post("/service-orders/" + orderId + "/payments")
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("{\"amount\":10.00,\"method\":\"CASH\"}"))
                    .andExpect(status().isUnauthorized());
        }
    }

    @Nested
    @DisplayName("GET /service-orders/{id}/payments")
    class FindByOrder {

        @Test
        @DisplayName("deve listar os pagamentos em ordem de data, com os estornados sinalizados")
        void shouldListPaymentsIncludingReversed() throws Exception {
            Long orderId = saveOrder(ServiceOrderStatus.COMPLETED, "100.00");
            Long wrong = paymentId(pay(orderId, "90.00", "CASH", admin));
            pay(orderId, "10.00", "PIX", operator).andExpect(status().isCreated());
            reverse(orderId, wrong, "Valor digitado errado", operator).andExpect(status().isOk());

            mockMvc.perform(authorized(get("/service-orders/" + orderId + "/payments")))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$", hasSize(2)))
                    .andExpect(jsonPath("$[0].id").value(wrong))
                    .andExpect(jsonPath("$[0].reversed").value(true))
                    .andExpect(jsonPath("$[0].reversalReason").value("Valor digitado errado"))
                    .andExpect(jsonPath("$[0].reversedByUserId").value(operator.getId()))
                    .andExpect(jsonPath("$[0].reversedByUserName").value("operator@test.com"))
                    .andExpect(jsonPath("$[0].reversedAt").isNotEmpty())
                    .andExpect(jsonPath("$[1].reversed").value(false))
                    .andExpect(jsonPath("$[1].reversalReason").value(nullValue()))
                    .andExpect(jsonPath("$[1].userName").value("operator@test.com"));
        }

        @Test
        @DisplayName("deve devolver lista vazia para OS sem pagamentos e 404 para OS inexistente")
        void shouldReturnEmptyListAndNotFound() throws Exception {
            Long orderId = saveOrder(ServiceOrderStatus.COMPLETED, "100.00");

            mockMvc.perform(authorized(get("/service-orders/" + orderId + "/payments")))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$", hasSize(0)));
            mockMvc.perform(authorized(get("/service-orders/999/payments"))).andExpect(status().isNotFound());
        }

        @Test
        @DisplayName("deve permitir ao operador consultar os pagamentos")
        void shouldLetOperatorListPayments() throws Exception {
            Long orderId = saveOrder(ServiceOrderStatus.COMPLETED, "100.00");
            pay(orderId, "10.00", "CASH", admin).andExpect(status().isCreated());

            mockMvc.perform(get("/service-orders/" + orderId + "/payments")
                    .header("Authorization", bearer(operator)))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$", hasSize(1)));
        }
    }

    @Nested
    @DisplayName("POST /service-orders/{id}/payments/{paymentId}/reversal")
    class Reversal {

        @Test
        @DisplayName("deve deixar o operador estornar o pagamento que ele mesmo registrou")
        void shouldLetOperatorReverseOwnPayment() throws Exception {
            Long orderId = saveOrder(ServiceOrderStatus.COMPLETED, "100.00");
            Long paymentId = paymentId(pay(orderId, "40.00", "CASH", operator));

            reverse(orderId, paymentId, "  Forma errada  ", operator)
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.reversed").value(true))
                    .andExpect(jsonPath("$.reversalReason").value("Forma errada"))
                    .andExpect(jsonPath("$.reversedByUserId").value(operator.getId()))
                    .andExpect(jsonPath("$.reversedAt").isNotEmpty())
                    .andExpect(jsonPath("$.amount").value(40.00));
        }

        @Test
        @DisplayName("deve deixar o operador estornar pagamento registrado por um administrador")
        void shouldLetOperatorReverseAdminPayment() throws Exception {
            Long orderId = saveOrder(ServiceOrderStatus.COMPLETED, "100.00");
            Long paymentId = paymentId(pay(orderId, "40.00", "CASH", admin));

            reverse(orderId, paymentId, "Engano", operator)
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.userId").value(admin.getId()))
                    .andExpect(jsonPath("$.reversedByUserId").value(operator.getId()));
        }

        @Test
        @DisplayName("deve deixar o operador estornar pagamento registrado por outro operador")
        void shouldLetOperatorReverseAnotherOperatorPayment() throws Exception {
            Long orderId = saveOrder(ServiceOrderStatus.COMPLETED, "100.00");
            Long paymentId = paymentId(pay(orderId, "40.00", "CASH", otherOperator));

            reverse(orderId, paymentId, "Engano", operator)
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.userId").value(otherOperator.getId()))
                    .andExpect(jsonPath("$.reversedByUserId").value(operator.getId()));
        }

        @Test
        @DisplayName("deve deixar o administrador estornar pagamento registrado por um operador")
        void shouldLetAdminReverseOperatorPayment() throws Exception {
            Long orderId = saveOrder(ServiceOrderStatus.COMPLETED, "100.00");
            Long paymentId = paymentId(pay(orderId, "40.00", "CASH", operator));

            reverse(orderId, paymentId, "Engano", admin)
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.userId").value(operator.getId()))
                    .andExpect(jsonPath("$.reversedByUserId").value(admin.getId()));
        }

        @Test
        @DisplayName("deve recalcular a situação e o restante, sem mudar o status da OS")
        void shouldRecalculateTotalsAndKeepOrderStatus() throws Exception {
            Long orderId = saveOrder(ServiceOrderStatus.COMPLETED, "100.00");
            Long first = paymentId(pay(orderId, "100.00", "CASH", admin));

            getOrder(orderId, admin).andExpect(jsonPath("$.paymentStatus").value("PAID"));
            reverse(orderId, first, "Engano", admin).andExpect(status().isOk());

            getOrder(orderId, admin)
                    .andExpect(jsonPath("$.status").value("COMPLETED"))
                    .andExpect(jsonPath("$.paymentStatus").value("UNPAID"))
                    .andExpect(jsonPath("$.paidAmount").value(0))
                    .andExpect(jsonPath("$.remainingAmount").value(100.00));
        }

        @Test
        @DisplayName("deve permitir registrar de novo o valor correto depois do estorno")
        void shouldAllowRegisteringAgainAfterReversal() throws Exception {
            Long orderId = saveOrder(ServiceOrderStatus.COMPLETED, "100.00");
            Long wrong = paymentId(pay(orderId, "100.00", "CASH", admin));
            pay(orderId, "1.00", "CASH", admin).andExpect(status().isBadRequest());

            reverse(orderId, wrong, "Era Pix", admin).andExpect(status().isOk());
            pay(orderId, "100.00", "PIX", admin).andExpect(status().isCreated());

            getOrder(orderId, admin)
                    .andExpect(jsonPath("$.paymentStatus").value("PAID"))
                    .andExpect(jsonPath("$.paidAmount").value(100.00));
        }

        @Test
        @DisplayName("deve calcular o limite ignorando os pagamentos estornados")
        void shouldComputeCapIgnoringReversedPayments() throws Exception {
            Long orderId = saveOrder(ServiceOrderStatus.COMPLETED, "100.00");
            Long wrong = paymentId(pay(orderId, "60.00", "CASH", admin));
            pay(orderId, "30.00", "CASH", admin).andExpect(status().isCreated());
            reverse(orderId, wrong, "Engano", admin).andExpect(status().isOk());

            pay(orderId, "70.00", "CASH", admin).andExpect(status().isCreated());
            pay(orderId, "0.01", "CASH", admin).andExpect(status().isBadRequest());
        }

        @Test
        @DisplayName("deve exigir o motivo do estorno")
        void shouldRequireReason() throws Exception {
            Long orderId = saveOrder(ServiceOrderStatus.COMPLETED, "100.00");
            Long paymentId = paymentId(pay(orderId, "40.00", "CASH", admin));

            reverse(orderId, paymentId, "   ", admin)
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.errors.reason").value("Motivo do estorno é obrigatório"));
            mockMvc.perform(authorized(post("/service-orders/" + orderId + "/payments/" + paymentId + "/reversal"))
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("{}"))
                    .andExpect(status().isBadRequest());
            reverse(orderId, paymentId, "a".repeat(256), admin).andExpect(status().isBadRequest());
            getOrder(orderId, admin).andExpect(jsonPath("$.paidAmount").value(40.00));
        }

        @Test
        @DisplayName("não deve estornar duas vezes o mesmo pagamento")
        void shouldRejectDoubleReversal() throws Exception {
            Long orderId = saveOrder(ServiceOrderStatus.COMPLETED, "100.00");
            Long paymentId = paymentId(pay(orderId, "40.00", "CASH", admin));
            reverse(orderId, paymentId, "Engano", admin).andExpect(status().isOk());

            reverse(orderId, paymentId, "De novo", operator)
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.message").value("Pagamento já estornado"));
        }

        @Test
        @DisplayName("deve responder 404 quando o pagamento é de outra OS ou não existe")
        void shouldReturnNotFoundWhenPaymentIsNotFromTheOrder() throws Exception {
            Long orderId = saveOrder(ServiceOrderStatus.COMPLETED, "100.00");
            Long otherOrderId = saveOrder(ServiceOrderStatus.COMPLETED, "100.00");
            Long paymentId = paymentId(pay(otherOrderId, "40.00", "CASH", admin));

            reverse(orderId, paymentId, "Engano", admin).andExpect(status().isNotFound());
            reverse(orderId, 999L, "Engano", admin).andExpect(status().isNotFound());
            reverse(999L, paymentId, "Engano", admin).andExpect(status().isNotFound());
            getOrder(otherOrderId, admin).andExpect(jsonPath("$.paidAmount").value(40.00));
        }
    }

    @Nested
    @DisplayName("GET /service-orders?paymentStatus=")
    class Filter {

        @Test
        @DisplayName("deve listar as ordens elegíveis não pagas, parciais e pagas")
        void shouldFilterByPaymentStatus() throws Exception {
            Long unpaid = saveOrder(ServiceOrderStatus.COMPLETED, "100.00");
            Long partial = saveOrder(ServiceOrderStatus.COMPLETED, "100.00");
            Long paid = saveOrder(ServiceOrderStatus.COMPLETED, "100.00");
            Long free = saveOrder(ServiceOrderStatus.COMPLETED, "0.00");
            Long advance = saveOrder(ServiceOrderStatus.IN_PROGRESS, "100.00");
            saveOrder(ServiceOrderStatus.CANCELLED, "100.00");
            pay(partial, "10.00", "CASH", admin).andExpect(status().isCreated());
            pay(paid, "100.00", "CASH", admin).andExpect(status().isCreated());

            assertThat(ids("UNPAID")).containsExactlyInAnyOrder(unpaid, advance);
            assertThat(ids("PARTIAL")).containsExactlyInAnyOrder(partial);
            assertThat(ids("PAID")).containsExactlyInAnyOrder(paid, free);
        }

        @Test
        @DisplayName("não deve contar pagamentos estornados na situação filtrada")
        void shouldIgnoreReversedPaymentsInFilter() throws Exception {
            Long orderId = saveOrder(ServiceOrderStatus.COMPLETED, "100.00");
            Long paymentId = paymentId(pay(orderId, "100.00", "CASH", admin));
            assertThat(ids("PAID")).containsExactlyInAnyOrder(orderId);

            reverse(orderId, paymentId, "Engano", admin).andExpect(status().isOk());

            assertThat(ids("PAID")).isEmpty();
            assertThat(ids("UNPAID")).containsExactlyInAnyOrder(orderId);
        }

        @Test
        @DisplayName("deve combinar o filtro com o status e com a busca")
        void shouldCombineWithStatusAndSearch() throws Exception {
            Long orderId = saveOrder(ServiceOrderStatus.COMPLETED, "100.00");

            mockMvc.perform(authorized(get("/service-orders"))
                    .param("paymentStatus", "UNPAID").param("status", "COMPLETED").param("search", "cliente"))
                    .andExpect(jsonPath("$.totalElements").value(1))
                    .andExpect(jsonPath("$.content[0].id").value(orderId));
            mockMvc.perform(authorized(get("/service-orders"))
                    .param("paymentStatus", "UNPAID").param("status", "OPEN"))
                    .andExpect(jsonPath("$.totalElements").value(0));
            mockMvc.perform(authorized(get("/service-orders"))
                    .param("paymentStatus", "UNPAID").param("search", "inexistente"))
                    .andExpect(jsonPath("$.totalElements").value(0));
        }

        @Test
        @DisplayName("deve recusar situação de pagamento desconhecida")
        void shouldRejectUnknownPaymentStatus() throws Exception {
            mockMvc.perform(authorized(get("/service-orders")).param("paymentStatus", "LATE"))
                    .andExpect(status().isBadRequest());
        }

        @Test
        @DisplayName("deve trazer a situação do pagamento nas ordens elegíveis da listagem")
        void shouldExposePaymentSummaryInList() throws Exception {
            Long partial = saveOrder(ServiceOrderStatus.COMPLETED, "100.00");
            pay(partial, "25.00", "CASH", admin).andExpect(status().isCreated());
            saveOrder(ServiceOrderStatus.OPEN, "100.00");

            mockMvc.perform(authorized(get("/service-orders")).param("status", "COMPLETED"))
                    .andExpect(jsonPath("$.content[0].paymentStatus").value("PARTIAL"))
                    .andExpect(jsonPath("$.content[0].paidAmount").value(25.00))
                    .andExpect(jsonPath("$.content[0].remainingAmount").value(75.00));
            mockMvc.perform(authorized(get("/service-orders")).param("status", "OPEN"))
                    .andExpect(jsonPath("$.content[0].paymentStatus").value("UNPAID"))
                    .andExpect(jsonPath("$.content[0].paidAmount").value(0))
                    .andExpect(jsonPath("$.content[0].remainingAmount").value(100));
        }

        @Test
        @DisplayName("o número de consultas da listagem não deve crescer com as ordens pagas")
        void shouldNotIssueQueriesPerOrder() throws Exception {
            Statistics statistics = entityManagerFactory.unwrap(SessionFactory.class).getStatistics();
            statistics.setStatisticsEnabled(true);
            try {
                savePaidOrder();
                long queriesForOneOrder = countListQueries(statistics);
                for (int i = 0; i < 4; i++) {
                    savePaidOrder();
                }

                assertThat(countListQueries(statistics)).isEqualTo(queriesForOneOrder);
            } finally {
                statistics.setStatisticsEnabled(false);
            }
        }

        private long countListQueries(Statistics statistics) throws Exception {
            statistics.clear();
            mockMvc.perform(authorized(get("/service-orders"))).andExpect(status().isOk());
            return statistics.getPrepareStatementCount();
        }

        private void savePaidOrder() throws Exception {
            Long orderId = saveOrder(ServiceOrderStatus.COMPLETED, "100.00");
            pay(orderId, "100.00", "CASH", admin).andExpect(status().isCreated());
        }

        private List<Long> ids(String paymentStatus) throws Exception {
            String body = mockMvc.perform(authorized(get("/service-orders")).param("paymentStatus", paymentStatus))
                    .andExpect(status().isOk())
                    .andReturn().getResponse().getContentAsString();
            List<Long> ids = new ArrayList<>();
            objectMapper.readTree(body).get("content").forEach(node -> ids.add(node.get("id").asLong()));
            return ids;
        }
    }

    @Test
    void shouldRequireApprovalAndApproveReversal(org.springframework.boot.test.system.CapturedOutput output) throws Exception {
        Long orderId = saveOrder(ServiceOrderStatus.COMPLETED, "100.00");
        Long paymentId = paymentId(pay(orderId, "40.00", "CASH", admin));
        reverse(orderId, paymentId, "Correction", otherOperator)
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.message").value("É necessária a aprovação do administrador para estornar pagamentos. Solicite o estorno."));
        Long requestId = requestReversal(orderId, paymentId, otherOperator);
        requestReversalAction(orderId, paymentId, operator).andExpect(status().isConflict());
        mockMvc.perform(authorized(get("/service-orders/{id}/payments", orderId)))
                .andExpect(jsonPath("$[0].reversalRequestPending").value(true))
                .andExpect(jsonPath("$[0].reversed").value(false));
        mockMvc.perform(get("/service-orders/{id}/payments/reversal-requests", orderId)
                        .header("Authorization", bearer(otherOperator)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].id").value(requestId));
        mockMvc.perform(authorized(get("/payment-reversal-requests")).param("status", "PENDING"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].orderId").value(orderId))
                .andExpect(jsonPath("$.content[0].paymentId").value(paymentId))
                .andExpect(jsonPath("$.content[0].amount").value(40.00))
                .andExpect(jsonPath("$.content[0].method").value("CASH"))
                .andExpect(jsonPath("$.content[0].requestedBy.id").value(otherOperator.getId()))
                .andExpect(jsonPath("$.content[0].requestedBy.name").value(otherOperator.getName()));
        decideReversal(requestId, "approve", admin).andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("APPROVED"))
                .andExpect(jsonPath("$.decidedBy.id").value(admin.getId()))
                .andExpect(jsonPath("$.decidedAt").isNotEmpty());
        decideReversal(requestId, "approve", admin).andExpect(status().isConflict());
        decideReversal(requestId, "deny", admin).andExpect(status().isConflict());
        mockMvc.perform(authorized(get("/service-orders/{id}/payments", orderId)))
                .andExpect(jsonPath("$[0].reversalRequestPending").value(false))
                .andExpect(jsonPath("$[0].reversed").value(true))
                .andExpect(jsonPath("$[0].reversedByUserId").value(admin.getId()))
                .andExpect(jsonPath("$[0].reversalReason").value("Correction"));
        requestReversalAction(orderId, paymentId, admin).andExpect(status().isBadRequest());
        mockMvc.perform(authorized(get("/payment-reversal-requests")).param("status", "PENDING"))
                .andExpect(jsonPath("$.totalElements").value(0));
        assertThat(output.getAll()).contains("event=PAYMENT_REVERSAL_REQUESTED", "event=PAYMENT_REVERSAL_APPROVED",
                "event=PAYMENT_REVERSED");
    }

    @Test
    void shouldDenyReversalAndAllowNewRequest(org.springframework.boot.test.system.CapturedOutput output) throws Exception {
        Long orderId = saveOrder(ServiceOrderStatus.COMPLETED, "100.00");
        Long paymentId = paymentId(pay(orderId, "40.00", "CASH", admin));
        Long requestId = requestReversal(orderId, paymentId, operator);
        decideReversal(requestId, "deny", admin).andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("DENIED"))
                .andExpect(jsonPath("$.denialReason").value("Decision"));
        mockMvc.perform(authorized(get("/service-orders/{id}/payments", orderId)))
                .andExpect(jsonPath("$[0].reversalRequestPending").value(false))
                .andExpect(jsonPath("$[0].reversed").value(false));
        Long nextId = requestReversal(orderId, paymentId, admin);
        mockMvc.perform(authorized(get("/service-orders/{id}/payments/reversal-requests", orderId)))
                .andExpect(jsonPath("$[0].id").value(nextId))
                .andExpect(jsonPath("$[1].id").value(requestId));
        assertThat(output.getAll()).contains("event=PAYMENT_REVERSAL_DENIED");
    }

    @Test
    void shouldClosePendingRequestWhenPaymentIsReversedDirectly() throws Exception {
        Long orderId = saveOrder(ServiceOrderStatus.COMPLETED, "100.00");
        Long paymentId = paymentId(pay(orderId, "40.00", "CASH", admin));
        Long requestId = requestReversal(orderId, paymentId, otherOperator);
        reverse(orderId, paymentId, "Direct correction", admin).andExpect(status().isOk())
                .andExpect(jsonPath("$.reversalRequestPending").value(false));
        decideReversal(requestId, "approve", admin).andExpect(status().isConflict());
        var closed = reversalRequestRepository.findById(requestId).orElseThrow();
        assertThat(closed.getStatus()).isEqualTo(PaymentReversalApprovalRequestStatus.DENIED);
        assertThat(closed.getDecidedBy()).isNull();
        assertThat(closed.getDecidedAt()).isNotNull();
        assertThat(closed.getDenialReason()).startsWith("Encerrada automaticamente");
        assertThat(auditEvents.findAll()).extracting(event -> event.getEvent())
                .contains("PAYMENT_REVERSED", "PAYMENT_REVERSAL_DENIED");
    }

    @Test
    void shouldValidateReversalRequestReason() throws Exception {
        Long orderId = saveOrder(ServiceOrderStatus.COMPLETED, "100.00");
        Long paymentId = paymentId(pay(orderId, "40.00", "CASH", admin));
        for (String reason : List.of("", "   ", "a".repeat(256))) {
            mockMvc.perform(post("/service-orders/{orderId}/payments/{paymentId}/reversal-requests", orderId, paymentId)
                            .header("Authorization", bearer(otherOperator)).contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(Map.of("reason", reason))))
                    .andExpect(status().isBadRequest());
        }
        assertThat(reversalRequestRepository.count()).isZero();
    }

    @Test
    void shouldRestrictReversalRequestEndpoints() throws Exception {
        Long orderId = saveOrder(ServiceOrderStatus.COMPLETED, "100.00");
        Long paymentId = paymentId(pay(orderId, "40.00", "CASH", admin));
        Long requestId = requestReversal(orderId, paymentId, otherOperator);
        User mechanic = createUser("mechanic@test.com", Role.MECANICO);
        reverse(orderId, paymentId, "Correction", mechanic).andExpect(status().isForbidden());
        requestReversalAction(orderId, paymentId, mechanic).andExpect(status().isForbidden());
        mockMvc.perform(get("/service-orders/{id}/payments/reversal-requests", orderId)
                        .header("Authorization", bearer(mechanic))).andExpect(status().isForbidden());
        for (User actor : List.of(operator, otherOperator, mechanic)) {
            decideReversal(requestId, "approve", actor).andExpect(status().isForbidden());
            decideReversal(requestId, "deny", actor).andExpect(status().isForbidden());
            mockMvc.perform(get("/payment-reversal-requests").header("Authorization", bearer(actor)))
                    .andExpect(status().isForbidden());
        }
        mockMvc.perform(authorized(get("/payment-reversal-requests")).param("sort", "reason"))
                .andExpect(status().isBadRequest());
    }

    private Long requestReversal(Long orderId, Long paymentId, User actor) throws Exception {
        String body = requestReversalAction(orderId, paymentId, actor).andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("PENDING"))
                .andReturn().getResponse().getContentAsString();
        return objectMapper.readTree(body).get("id").asLong();
    }

    private ResultActions requestReversalAction(Long orderId, Long paymentId, User actor) throws Exception {
        return mockMvc.perform(post("/service-orders/{orderId}/payments/{paymentId}/reversal-requests", orderId, paymentId)
                .header("Authorization", bearer(actor)).contentType(MediaType.APPLICATION_JSON)
                .content("{\"reason\":\"Correction\"}"));
    }

    private ResultActions decideReversal(Long id, String decision, User actor) throws Exception {
        return mockMvc.perform(post("/payment-reversal-requests/{id}/" + decision, id)
                .header("Authorization", bearer(actor)).contentType(MediaType.APPLICATION_JSON)
                .content("{\"reason\":\"Decision\"}"));
    }

    private Long saveOrder(ServiceOrderStatus status, String total) {
        return serviceOrderRepository.save(ServiceOrder.builder()
                .client(client)
                .vehicle(vehicle)
                .user(admin)
                .status(status)
                .approvedAt(status == ServiceOrderStatus.QUOTE || status == ServiceOrderStatus.REJECTED ? null : LocalDateTime.now())
                .approvedTotal(status == ServiceOrderStatus.QUOTE || status == ServiceOrderStatus.REJECTED ? null : new BigDecimal(total))
                .totalAmount(new BigDecimal(total))
                .build()).getId();
    }

    private ResultActions getOrder(Long orderId, User user) throws Exception {
        return mockMvc.perform(get("/service-orders/" + orderId).header("Authorization", bearer(user)));
    }

    private ResultActions pay(Long orderId, String amount, String method, User user) throws Exception {
        return postPayment(orderId, "{\"amount\":" + amount + ",\"method\":\"" + method + "\"}", user);
    }

    private ResultActions postPayment(Long orderId, String body, User user) throws Exception {
        return mockMvc.perform(post("/service-orders/" + orderId + "/payments")
                .header("Authorization", bearer(user))
                .contentType(MediaType.APPLICATION_JSON)
                .content(body));
    }

    private ResultActions reverse(Long orderId, Long paymentId, String reason, User user) throws Exception {
        return mockMvc.perform(post("/service-orders/" + orderId + "/payments/" + paymentId + "/reversal")
                .header("Authorization", bearer(user))
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(Map.of("reason", reason))));
    }

    private Long paymentId(ResultActions registered) throws Exception {
        String body = registered.andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        return objectMapper.readTree(body).get("id").asLong();
    }
}
