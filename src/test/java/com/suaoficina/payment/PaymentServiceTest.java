package com.suaoficina.payment;

import com.suaoficina.exception.BusinessException;
import com.suaoficina.exception.ResourceNotFoundException;
import com.suaoficina.serviceorder.ServiceOrder;
import com.suaoficina.serviceorder.ServiceOrderRepository;
import com.suaoficina.serviceorder.ServiceOrderStatus;
import com.suaoficina.user.Role;
import com.suaoficina.user.User;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class PaymentServiceTest {

    @Mock
    private PaymentRepository paymentRepository;

    @Mock
    private PaymentReversalRequestRepository reversalRequestRepository;

    @Mock
    private ServiceOrderRepository serviceOrderRepository;

    private PaymentService paymentService;

    private User admin;
    private User operator;
    private ServiceOrder order;

    @BeforeEach
    void setUp() {
        paymentService = new PaymentService(paymentRepository, reversalRequestRepository, serviceOrderRepository, new com.suaoficina.audit.AuditLogger(org.mockito.Mockito.mock(com.suaoficina.audit.AuditEventWriter.class), java.time.Clock.systemUTC()), java.time.Clock.systemDefaultZone());
        admin = user(1L, Role.ADMIN);
        operator = user(2L, Role.OPERADOR);
        operator.setCanReversePayments(true);
        order = ServiceOrder.builder()
                .status(ServiceOrderStatus.COMPLETED)
                .totalAmount(new BigDecimal("100.00"))
                .build();
        order.setId(10L);
        order.setCreatedAt(LocalDateTime.of(2026, 1, 1, 0, 0));
    }

    @Nested
    @DisplayName("register")
    class Register {

        @Test
        void shouldUseInjectedClockAndRejectFutureDatesBeyondTolerance() {
            java.time.Clock clock = java.time.Clock.fixed(java.time.Instant.parse("2026-01-10T12:00:00Z"), java.time.ZoneOffset.UTC);
            paymentService = new PaymentService(paymentRepository, reversalRequestRepository, serviceOrderRepository,
                    new com.suaoficina.audit.AuditLogger(org.mockito.Mockito.mock(com.suaoficina.audit.AuditEventWriter.class), java.time.Clock.systemUTC()), clock);
            stubOrder();
            LocalDateTime now = LocalDateTime.now(clock);
            assertThatThrownBy(() -> paymentService.register(10L, request("10.00", PaymentMethod.PIX, now.plusMinutes(3)), admin))
                    .isInstanceOf(BusinessException.class)
                    .hasMessage("A data do pagamento não pode ser futura");
            assertThatThrownBy(() -> paymentService.register(10L, request("10.00", PaymentMethod.PIX, order.getCreatedAt().minusSeconds(1)), admin))
                    .isInstanceOf(BusinessException.class)
                    .hasMessage("A data do pagamento não pode ser anterior à criação da ordem de serviço");
            stubPaid(null);
            stubSave();
            assertThat(paymentService.register(10L, request("10.00", PaymentMethod.PIX, null), admin).paidAt()).isEqualTo(now);
            assertThat(paymentService.register(10L, request("10.00", PaymentMethod.PIX, now.plusMinutes(2)), admin).paidAt())
                    .isEqualTo(now.plusMinutes(2));
        }


        @Test
        @DisplayName("deve registrar o pagamento com a data atual quando ela não é informada")
        void shouldRegisterPaymentWithCurrentDateByDefault() {
            stubOrder();
            stubPaid(null);
            stubSave();

            LocalDateTime before = LocalDateTime.now();
            PaymentResponse result = paymentService.register(10L, request("40.00", PaymentMethod.PIX, null), operator);

            assertThat(result.amount()).isEqualByComparingTo("40.00");
            assertThat(result.method()).isEqualTo(PaymentMethod.PIX);
            assertThat(result.paidAt()).isBetween(before.truncatedTo(java.time.temporal.ChronoUnit.MICROS), LocalDateTime.now());
            assertThat(result.userId()).isEqualTo(2L);
            assertThat(result.reversed()).isFalse();
        }

        @Test
        @DisplayName("deve manter a data informada")
        void shouldKeepInformedDate() {
            stubOrder();
            stubPaid(null);
            stubSave();
            LocalDateTime paidAt = LocalDateTime.of(2026, 1, 5, 10, 30);

            PaymentResponse result = paymentService.register(10L, request("40.00", PaymentMethod.CASH, paidAt), admin);

            assertThat(result.paidAt()).isEqualTo(paidAt);
        }

        @ParameterizedTest
        @CsvSource({ "0.00, 100.00", "60.00, 40.00", "99.99, 0.01" })
        @DisplayName("deve aceitar pagamento até o valor restante")
        void shouldAcceptPaymentUpToRemaining(String alreadyPaid, String amount) {
            stubOrder();
            stubPaid(new BigDecimal(alreadyPaid));
            stubSave();

            PaymentResponse result = paymentService.register(10L, request(amount, PaymentMethod.CREDIT_CARD, null), admin);

            assertThat(result.amount()).isEqualByComparingTo(amount);
        }

        @ParameterizedTest
        @CsvSource({ "0.00, 100.01", "60.00, 40.01", "100.00, 0.01" })
        @DisplayName("não deve aceitar pagamento maior que o valor restante")
        void shouldRejectPaymentAboveRemaining(String alreadyPaid, String amount) {
            stubOrder();
            stubPaid(new BigDecimal(alreadyPaid));

            assertThatThrownBy(() -> paymentService.register(10L, request(amount, PaymentMethod.CREDIT_CARD, null), admin))
                    .isInstanceOf(BusinessException.class)
                    .hasMessageContaining("não pode ser maior que o valor restante");

            verify(paymentRepository, never()).save(any());
        }

        @Test
        @DisplayName("não deve aceitar pagamento em OS de valor zero")
        void shouldRejectPaymentOnZeroTotalOrder() {
            order.setTotalAmount(BigDecimal.ZERO.setScale(2));
            stubOrder();
            stubPaid(null);

            assertThatThrownBy(() -> paymentService.register(10L, request("1.00", PaymentMethod.CASH, null), admin))
                    .isInstanceOf(BusinessException.class);

            verify(paymentRepository, never()).save(any());
        }

        @ParameterizedTest
        @EnumSource(value = ServiceOrderStatus.class, names = { "QUOTE", "OPEN", "IN_PROGRESS", "WAITING_PARTS", "CANCELLED", "REJECTED" })
        @DisplayName("não deve aceitar pagamento em OS não elegível")
        void shouldRejectPaymentOnIneligibleOrder(ServiceOrderStatus status) {
            order.setStatus(status);
            stubOrder();

            assertThatThrownBy(() -> paymentService.register(10L, request("10.00", PaymentMethod.CASH, null), admin))
                    .isInstanceOf(BusinessException.class)
                    .hasMessage("Só é possível registrar pagamento em OS aprovada ou concluída");

            verify(paymentRepository, never()).save(any());
        }

        @Test
        @DisplayName("deve lançar exceção quando a OS não existe")
        void shouldThrowWhenOrderNotFound() {
            when(serviceOrderRepository.findByIdWithLock(99L)).thenReturn(Optional.empty());

            assertThatThrownBy(() -> paymentService.register(99L, request("10.00", PaymentMethod.CASH, null), admin))
                    .isInstanceOf(ResourceNotFoundException.class);
        }
    }

    @Nested
    @DisplayName("reverse")
    class Reverse {

        @Test
        @DisplayName("deve estornar guardando quem estornou, quando e o motivo, sem apagar o pagamento")
        void shouldReverseKeepingWhoWhenAndWhy() {
            Payment payment = payment(5L, admin);
            stubOrder();
            when(paymentRepository.findByIdAndServiceOrderId(5L, 10L)).thenReturn(Optional.of(payment));
            stubSave();

            LocalDateTime before = LocalDateTime.now();
            PaymentResponse result = paymentService.reverse(10L, 5L,
                    new PaymentReversalRequest("Valor digitado errado"), operator);

            assertThat(result.reversed()).isTrue();
            assertThat(result.reversedByUserId()).isEqualTo(2L);
            assertThat(result.reversalReason()).isEqualTo("Valor digitado errado");
            assertThat(result.reversedAt()).isBetween(before, LocalDateTime.now());
            assertThat(result.amount()).isEqualByComparingTo("30.00");
            ArgumentCaptor<Payment> saved = ArgumentCaptor.forClass(Payment.class);
            verify(paymentRepository).save(saved.capture());
            assertThat(saved.getValue()).isSameAs(payment);
            assertThat(order.getStatus()).isEqualTo(ServiceOrderStatus.COMPLETED);
        }

        @Test
        void shouldClosePendingRequestForDirectReversal() {
            Payment payment = payment(5L, admin);
            stubOrder();
            when(paymentRepository.findByIdAndServiceOrderId(5L, 10L)).thenReturn(Optional.of(payment));
            stubSave();
            var pending = PaymentReversalApprovalRequest.builder().payment(payment).requestedBy(operator).build();
            pending.setId(20L);
            when(reversalRequestRepository.findByPaymentIdAndStatus(5L, PaymentReversalApprovalRequestStatus.PENDING))
                    .thenReturn(Optional.of(pending));

            paymentService.reverse(10L, 5L, new PaymentReversalRequest("Correction"), operator);

            assertThat(pending.getStatus()).isEqualTo(PaymentReversalApprovalRequestStatus.DENIED);
            assertThat(pending.getDecidedBy()).isNull();
            assertThat(pending.getDecidedAt()).isNotNull();
            assertThat(pending.getDenialReason()).startsWith("Encerrada automaticamente");
            verify(reversalRequestRepository).save(pending);
        }

        @Test
        @DisplayName("deve deixar qualquer usuário permitido estornar pagamento de outro")
        void shouldLetAnyAllowedUserReverseAnotherUsersPayment() {
            Payment payment = payment(5L, operator);
            stubOrder();
            when(paymentRepository.findByIdAndServiceOrderId(5L, 10L)).thenReturn(Optional.of(payment));
            stubSave();

            PaymentResponse result = paymentService.reverse(10L, 5L, new PaymentReversalRequest("Engano"), admin);

            assertThat(result.reversedByUserId()).isEqualTo(1L);
            assertThat(result.userId()).isEqualTo(2L);
        }

        @Test
        @DisplayName("não deve estornar duas vezes o mesmo pagamento")
        void shouldRejectDoubleReversal() {
            Payment payment = payment(5L, admin);
            payment.reverse(admin, "Engano", LocalDateTime.now());
            stubOrder();
            when(paymentRepository.findByIdAndServiceOrderId(5L, 10L)).thenReturn(Optional.of(payment));

            assertThatThrownBy(() -> paymentService.reverse(10L, 5L, new PaymentReversalRequest("Outra vez"), admin))
                    .isInstanceOf(BusinessException.class)
                    .hasMessage("Pagamento já estornado");

            verify(paymentRepository, never()).save(any());
        }

        @Test
        @DisplayName("deve lançar exceção quando o pagamento não é da OS")
        void shouldThrowWhenPaymentDoesNotBelongToOrder() {
            stubOrder();
            when(paymentRepository.findByIdAndServiceOrderId(5L, 10L)).thenReturn(Optional.empty());

            assertThatThrownBy(() -> paymentService.reverse(10L, 5L, new PaymentReversalRequest("Engano"), admin))
                    .isInstanceOf(ResourceNotFoundException.class);
        }
    }

    @Nested
    @DisplayName("findByOrder")
    class FindByOrder {

        @Test
        @DisplayName("deve lançar exceção quando a OS não existe")
        void shouldThrowWhenOrderNotFound() {
            when(serviceOrderRepository.existsById(99L)).thenReturn(false);

            assertThatThrownBy(() -> paymentService.findByOrder(99L))
                    .isInstanceOf(ResourceNotFoundException.class);
        }
    }

    @Nested
    @DisplayName("PaymentSummary")
    class Summary {

        @ParameterizedTest
        @CsvSource({
                "100.00, , UNPAID, 0, 100.00",
                "100.00, 0.00, UNPAID, 0.00, 100.00",
                "100.00, 30.00, PARTIAL, 30.00, 70.00",
                "100.00, 99.99, PARTIAL, 99.99, 0.01",
                "100.00, 100.00, PAID, 100.00, 0.00",
                "0.00, , PAID, 0, 0.00" })
        @DisplayName("deve derivar a situação, o valor pago e o restante")
        void shouldDeriveStatusPaidAndRemaining(String total, String paid, PaymentStatus expected, String expectedPaid,
                String expectedRemaining) {
            order.setTotalAmount(new BigDecimal(total));

            PaymentSummary summary = PaymentSummary.of(order, paid == null ? null : new BigDecimal(paid));

            assertThat(summary.status()).isEqualTo(expected);
            assertThat(summary.paidAmount()).isEqualByComparingTo(expectedPaid);
            assertThat(summary.remainingAmount()).isEqualByComparingTo(expectedRemaining);
        }

        @ParameterizedTest
        @EnumSource(value = ServiceOrderStatus.class, names = { "QUOTE", "OPEN", "IN_PROGRESS", "WAITING_PARTS", "CANCELLED", "REJECTED" })
        @DisplayName("não deve ter situação de pagamento em OS não elegível")
        void shouldHaveNoSummaryWhenOrderIsIneligible(ServiceOrderStatus status) {
            order.setStatus(status);

            assertThat(PaymentSummary.of(order, null)).isNull();
        }
    }

    @ParameterizedTest
    @EnumSource(value = ServiceOrderStatus.class, names = {"OPEN", "IN_PROGRESS", "WAITING_PARTS"})
    void shouldRegisterAdvanceOnApprovedOrder(ServiceOrderStatus status) {
        order.setStatus(status);
        order.setApprovedAt(LocalDateTime.now());
        stubOrder();
        stubPaid(null);
        stubSave();

        assertThat(paymentService.register(10L, request("10.00", PaymentMethod.DEBIT_CARD, null), admin).method())
                .isEqualTo(PaymentMethod.DEBIT_CARD);
        assertThat(PaymentSummary.of(order, new BigDecimal("10.00")).status()).isEqualTo(PaymentStatus.PARTIAL);
    }

    @Test
    void shouldRejectNewLegacyCardPayment() {
        stubOrder();

        assertThatThrownBy(() -> paymentService.register(10L, request("10.00", PaymentMethod.CARD, null), admin))
                .isInstanceOf(BusinessException.class)
                .hasMessage("Informe cartão de crédito ou débito");
        verify(paymentRepository, never()).save(any());
    }

    private void stubOrder() {
        when(serviceOrderRepository.findByIdWithLock(10L)).thenReturn(Optional.of(order));
    }

    private void stubPaid(BigDecimal paid) {
        when(paymentRepository.sumActiveAmountByServiceOrderId(10L)).thenReturn(paid);
    }

    private void stubSave() {
        when(paymentRepository.save(any(Payment.class))).thenAnswer(i -> i.getArgument(0));
    }

    private PaymentRequest request(String amount, PaymentMethod method, LocalDateTime paidAt) {
        return PaymentRequest.builder().amount(new BigDecimal(amount)).method(method).paidAt(paidAt).build();
    }

    private Payment payment(Long id, User author) {
        Payment result = Payment.builder()
                .serviceOrder(order)
                .amount(new BigDecimal("30.00"))
                .method(PaymentMethod.CASH)
                .paidAt(LocalDateTime.now())
                .user(author)
                .build();
        result.setId(id);
        return result;
    }

    private User user(Long id, Role role) {
        User result = User.builder().name("Usuário " + id).role(role).build();
        result.setId(id);
        return result;
    }
}
