package com.suaoficina.payable;

import com.suaoficina.audit.AuditLogger;
import com.suaoficina.exception.BusinessException;
import com.suaoficina.exception.ResourceNotFoundException;
import com.suaoficina.payment.PaymentMethod;
import com.suaoficina.shared.DatePeriod;
import com.suaoficina.shared.SortableFields;
import com.suaoficina.supplier.Supplier;
import com.suaoficina.supplier.SupplierRepository;
import com.suaoficina.user.User;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.time.temporal.ChronoUnit;
import java.util.Objects;

@Service
@RequiredArgsConstructor
public class PayableService {
    private static final SortableFields SORTABLE_FIELDS = SortableFields.of("dueDate", "amount", "createdAt", "id");
    private final PayableRepository repository;
    private final SupplierRepository suppliers;
    private final AuditLogger auditLogger;
    private final Clock clock;

    @Transactional(readOnly = true)
    public Page<PayableResponse> findAll(PayableStatus status, Boolean overdue, Long supplierId,
            LocalDate dueFrom, LocalDate dueTo, String search, Pageable pageable) {
        DatePeriod.of(dueFrom, dueTo, "vencimento");
        LocalDate today = LocalDate.now(clock);
        return repository.search(status, supplierId, dueFrom, dueTo, overdue, today,
                Objects.requireNonNullElse(search, "").trim(), SORTABLE_FIELDS.apply(pageable))
                .map(entity -> PayableResponse.fromEntity(entity, today));
    }

    @Transactional(readOnly = true)
    public PayableResponse findById(Long id) {
        return response(repository.findById(id).orElseThrow(() -> notFound(id)));
    }

    @Transactional
    public PayableResponse create(PayableRequest request, User user) {
        Payable entity = new Payable();
        entity.setUser(user);
        apply(entity, request);
        return save(entity, "PAYABLE_CREATED");
    }

    @Transactional
    public PayableResponse update(Long id, PayableRequest request) {
        Payable entity = lock(id);
        if (entity.getStatus() != PayableStatus.OPEN) {
            throw new BusinessException("Conta já paga ou cancelada não pode ser alterada");
        }
        apply(entity, request);
        return save(entity, "PAYABLE_UPDATED");
    }

    @Transactional
    public PayableResponse pay(Long id, PayablePaymentRequest request) {
        Payable entity = lock(id);
        if (entity.getStatus() == PayableStatus.PAID) {
            throw new BusinessException("Conta já paga");
        }
        if (entity.getStatus() == PayableStatus.CANCELLED) {
            throw new BusinessException("Conta cancelada não pode ser paga");
        }
        if (request.paymentMethod() == PaymentMethod.CARD) {
            throw new BusinessException("Informe cartão de crédito ou débito");
        }
        LocalDateTime now = LocalDateTime.now(clock);
        LocalDateTime paidAt = Objects.requireNonNullElse(request.paidAt(), now);
        if (paidAt.isAfter(now)) {
            throw new BusinessException("A data do pagamento não pode ser futura");
        }
        entity.setPaidAt(paidAt.truncatedTo(ChronoUnit.MICROS));
        entity.setPaidAmount(Objects.requireNonNullElse(request.paidAmount(), entity.getAmount()).setScale(2));
        entity.setPaymentMethod(request.paymentMethod());
        entity.setStatus(PayableStatus.PAID);
        return save(entity, "PAYABLE_PAID");
    }

    @Transactional
    public PayableResponse cancel(Long id, PayableCancellationRequest request) {
        Payable entity = lock(id);
        if (entity.getStatus() != PayableStatus.OPEN) {
            throw new BusinessException("Conta já paga ou cancelada não pode ser cancelada");
        }
        entity.setStatus(PayableStatus.CANCELLED);
        entity.setCancellationReason(request == null ? null : request.reason());
        return save(entity, "PAYABLE_CANCELLED");
    }

    @Transactional(readOnly = true)
    public PayableSummary summary() {
        LocalDate today = LocalDate.now(clock);
        YearMonth month = YearMonth.from(today);
        PayableSummary totals = repository.summarize(today, today.plusDays(7),
                month.atDay(1).atStartOfDay(), month.plusMonths(1).atDay(1).atStartOfDay());
        return new PayableSummary(totals.openCount(), totals.openTotal().setScale(2), totals.overdueCount(),
                totals.overdueTotal().setScale(2), totals.dueTodayTotal().setScale(2),
                totals.dueNext7DaysTotal().setScale(2), totals.paidThisMonthTotal().setScale(2));
    }

    private void apply(Payable entity, PayableRequest request) {
        Supplier supplier = null;
        if (request.supplierId() != null) {
            supplier = suppliers.findByIdWithLock(request.supplierId())
                    .orElseThrow(() -> new ResourceNotFoundException("Fornecedor", request.supplierId()));
            if (!supplier.getActive()) {
                throw new BusinessException("Fornecedor inativo");
            }
        }
        entity.setSupplier(supplier);
        entity.setDescription(request.description());
        entity.setAmount(request.amount().setScale(2));
        entity.setDueDate(request.dueDate());
        entity.setNotes(request.notes());
        entity.setInvoiceNumber(request.invoiceNumber());
    }

    private Payable lock(Long id) {
        return repository.findByIdWithLock(id).orElseThrow(() -> notFound(id));
    }

    private ResourceNotFoundException notFound(Long id) {
        return new ResourceNotFoundException("Conta a pagar não encontrada com id: " + id);
    }

    private PayableResponse response(Payable entity) {
        return PayableResponse.fromEntity(entity, LocalDate.now(clock));
    }

    private PayableResponse save(Payable entity, String event) {
        Payable saved = repository.saveAndFlush(entity);
        auditLogger.event(event, auditLogger.actor(), "payableId", saved.getId());
        return response(saved);
    }
}
