package com.suaoficina.payment;

import com.suaoficina.audit.AuditLogger;
import com.suaoficina.exception.BusinessException;
import com.suaoficina.exception.ConflictException;
import com.suaoficina.exception.ForbiddenOperationException;
import com.suaoficina.shared.SortableFields;
import com.suaoficina.user.Role;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import com.suaoficina.exception.IdempotencyConflictException;
import com.suaoficina.exception.ResourceNotFoundException;
import com.suaoficina.serviceorder.ServiceOrder;
import com.suaoficina.serviceorder.ServiceOrderRepository;
import com.suaoficina.user.User;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.HashSet;
import java.util.Set;

@Service
@RequiredArgsConstructor
public class PaymentService {

    private static final SortableFields SORTABLE_FIELDS = SortableFields.of("id", "requestedAt", "decidedAt", "status");
    private static final PaymentReversalApprovalRequestStatus PENDING = PaymentReversalApprovalRequestStatus.PENDING;

    private final PaymentRepository paymentRepository;
    private final PaymentReversalRequestRepository reversalRequestRepository;
    private final ServiceOrderRepository serviceOrderRepository;
    private final AuditLogger auditLogger;
    private final Clock clock;

    @Transactional(readOnly = true)
    public List<PaymentResponse> findByOrder(Long orderId) {
        if (!serviceOrderRepository.existsById(orderId)) {
            throw orderNotFound(orderId);
        }
        Set<Long> pending = new HashSet<>(reversalRequestRepository.findPaymentIdsByOrderAndStatus(orderId, PENDING));
        return paymentRepository.findAllByServiceOrderId(orderId).stream()
                .map(payment -> PaymentResponse.fromEntity(payment, pending.contains(payment.getId())))
                .toList();
    }

    @Transactional
    public PaymentResponse register(Long orderId, PaymentRequest request, User currentUser) {
        return register(orderId, request, currentUser, null).payment();
    }

    @Transactional
    public PaymentRegistration register(Long orderId, PaymentRequest request, User currentUser, String key) {
        if (key != null && !key.matches("[A-Za-z0-9_-]{1,64}")) {
            throw new BusinessException("Chave de idempotência inválida");
        }
        ServiceOrder order = getOrderForUpdate(orderId);
        if (key != null) {
            Payment existing = paymentRepository.findByServiceOrderIdAndIdempotencyKey(orderId, key).orElse(null);
            if (existing != null) {
                if (existing.getAmount().compareTo(request.amount()) != 0 || existing.getMethod() != request.method()
                        || (request.paidAt() != null && !existing.getPaidAt().equals(request.paidAt().truncatedTo(ChronoUnit.MICROS)))) {
                    throw new IdempotencyConflictException();
                }
                auditLogger.event("PAYMENT_IDEMPOTENT_REPLAY", currentUser.getId(), "orderId", orderId, "paymentId", existing.getId());
                return new PaymentRegistration(toResponse(existing), true);
            }
        }
        assertPayable(order);
        if (request.method() == PaymentMethod.CARD) {
            throw new BusinessException("Informe cartão de crédito ou débito");
        }
        LocalDateTime now = LocalDateTime.now(clock);
        LocalDateTime paidAt = request.paidAt() == null ? now : request.paidAt();
        if (request.paidAt() != null && paidAt.isAfter(now.plusMinutes(2))) {
            throw new BusinessException("A data do pagamento não pode ser futura");
        }
        if (request.paidAt() != null && paidAt.isBefore(order.getCreatedAt())) {
            throw new BusinessException("A data do pagamento não pode ser anterior à criação da ordem de serviço");
        }
        assertWithinRemaining(order, request.amount());

        Payment payment = Payment.builder()
                .serviceOrder(order)
                .amount(request.amount())
                .method(request.method())
                .paidAt(paidAt.truncatedTo(ChronoUnit.MICROS))
                .idempotencyKey(key)
                .user(currentUser)
                .build();

        Payment saved = paymentRepository.save(payment);
        auditLogger.event("PAYMENT_REGISTERED", currentUser.getId(), "orderId", orderId, "paymentId", saved.getId(),
                "amount", saved.getAmount(), "method", saved.getMethod());
        return new PaymentRegistration(PaymentResponse.fromEntity(saved, false), false);
    }

    @Transactional
    public PaymentResponse reverse(Long orderId, Long paymentId, PaymentReversalRequest request, User currentUser) {
        if (!currentUser.isAdmin() && !(currentUser.getRole() == Role.OPERADOR && currentUser.isCanReversePayments())) {
            throw new ForbiddenOperationException("É necessária a aprovação do administrador para estornar pagamentos. Solicite o estorno.");
        }
        getOrderForUpdate(orderId);
        Payment payment = findPayment(orderId, paymentId);
        Payment reversed = reversePayment(payment, request.reason(), currentUser);
        reversalRequestRepository.findByPaymentIdAndStatus(paymentId, PENDING)
                .ifPresent(pending -> {
                    pending.deny(null, LocalDateTime.now(clock), "Encerrada automaticamente: o pagamento foi estornado");
                    reversalRequestRepository.save(pending);
                    auditLogger.event("PAYMENT_REVERSAL_DENIED", currentUser.getId(), "requestId", pending.getId());
                });
        return toResponse(reversed);
    }

    @Transactional
    public PaymentReversalRequestResponse requestReversal(Long orderId, Long paymentId, String reason, User currentUser) {
        getOrderForUpdate(orderId);
        Payment payment = findPayment(orderId, paymentId);
        assertNotReversed(payment);
        if (reversalRequestRepository.existsByPaymentIdAndStatus(paymentId, PENDING)) {
            throw new ConflictException("Já existe uma solicitação de estorno pendente para este pagamento");
        }
        PaymentReversalApprovalRequest request = reversalRequestRepository.save(PaymentReversalApprovalRequest.builder()
                .payment(payment)
                .requestedBy(currentUser)
                .reason(reason)
                .requestedAt(LocalDateTime.now(clock))
                .build());
        auditLogger.event("PAYMENT_REVERSAL_REQUESTED", currentUser.getId(), "orderId", orderId,
                "paymentId", paymentId, "requestId", request.getId());
        return PaymentReversalRequestResponse.fromEntity(request);
    }

    @Transactional(readOnly = true)
    public List<PaymentReversalRequestResponse> findReversalRequests(Long orderId) {
        if (!serviceOrderRepository.existsById(orderId)) {
            throw orderNotFound(orderId);
        }
        return reversalRequestRepository.findByPaymentServiceOrderIdOrderByRequestedAtDescIdDesc(orderId).stream()
                .map(PaymentReversalRequestResponse::fromEntity)
                .toList();
    }

    @Transactional(readOnly = true)
    public Page<PaymentReversalRequestResponse> findReversalRequests(PaymentReversalApprovalRequestStatus status, Pageable pageable) {
        return reversalRequestRepository.search(status, SORTABLE_FIELDS.apply(pageable))
                .map(PaymentReversalRequestResponse::fromEntity);
    }

    @Transactional
    public PaymentReversalRequestResponse approveReversal(Long id, User currentUser) {
        PaymentReversalApprovalRequest request = getPendingRequestForUpdate(id);
        Payment payment = request.getPayment();
        reversePayment(payment, request.getReason(), currentUser);
        request.approve(currentUser, LocalDateTime.now(clock));
        reversalRequestRepository.save(request);
        auditLogger.event("PAYMENT_REVERSAL_APPROVED", currentUser.getId(), "orderId", payment.getServiceOrder().getId(),
                "paymentId", payment.getId(), "requestId", id);
        return PaymentReversalRequestResponse.fromEntity(request);
    }

    @Transactional
    public PaymentReversalRequestResponse denyReversal(Long id, String reason, User currentUser) {
        PaymentReversalApprovalRequest request = getPendingRequestForUpdate(id);
        request.deny(currentUser, LocalDateTime.now(clock), reason);
        reversalRequestRepository.save(request);
        auditLogger.event("PAYMENT_REVERSAL_DENIED", currentUser.getId(), "requestId", id);
        return PaymentReversalRequestResponse.fromEntity(request);
    }

    private PaymentReversalApprovalRequest getPendingRequestForUpdate(Long id) {
        Long orderId = reversalRequestRepository.findOrderId(id)
                .orElseThrow(() -> new ResourceNotFoundException("Solicitação de estorno", id));
        getOrderForUpdate(orderId);
        PaymentReversalApprovalRequest request = reversalRequestRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Solicitação de estorno", id));
        if (!request.isPending()) {
            throw new ConflictException("Solicitação já decidida");
        }
        return request;
    }

    private Payment findPayment(Long orderId, Long paymentId) {
        return paymentRepository.findByIdAndServiceOrderId(paymentId, orderId)
                .orElseThrow(() -> new ResourceNotFoundException("Pagamento", paymentId));
    }

    private void assertNotReversed(Payment payment) {
        if (payment.isReversed()) {
            throw new BusinessException("Pagamento já estornado");
        }
    }

    private Payment reversePayment(Payment payment, String reason, User currentUser) {
        assertNotReversed(payment);
        payment.reverse(currentUser, reason, LocalDateTime.now(clock));
        Payment saved = paymentRepository.save(payment);
        auditLogger.event("PAYMENT_REVERSED", currentUser.getId(), "orderId", payment.getServiceOrder().getId(),
                "paymentId", saved.getId(), "amount", saved.getAmount());
        return saved;
    }

    private PaymentResponse toResponse(Payment payment) {
        return PaymentResponse.fromEntity(payment, reversalRequestRepository.existsByPaymentIdAndStatus(payment.getId(), PENDING));
    }

    private ServiceOrder getOrderForUpdate(Long orderId) {
        return serviceOrderRepository.findByIdWithLock(orderId)
                .orElseThrow(() -> orderNotFound(orderId));
    }

    private ResourceNotFoundException orderNotFound(Long orderId) {
        return new ResourceNotFoundException("Ordem de serviço não encontrada com id: " + orderId);
    }

    private void assertPayable(ServiceOrder order) {
        if (!order.acceptsPayments()) {
            throw new BusinessException("Só é possível registrar pagamento em OS aprovada ou concluída");
        }
    }

    private void assertWithinRemaining(ServiceOrder order, BigDecimal amount) {
        BigDecimal paid = paymentRepository.sumActiveAmountByServiceOrderId(order.getId());
        BigDecimal remaining = order.payableTotal().subtract(paid == null ? BigDecimal.ZERO : paid);
        if (amount.compareTo(remaining) > 0) {
            throw new BusinessException("Pagamento (R$ " + amount + ") não pode ser maior que o valor restante da OS (R$ "
                    + remaining + ")");
        }
    }
}
