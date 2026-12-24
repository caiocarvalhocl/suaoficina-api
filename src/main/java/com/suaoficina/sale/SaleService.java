package com.suaoficina.sale;

import com.suaoficina.audit.AuditLogger;
import com.suaoficina.client.ClientRepository;
import com.suaoficina.exception.*;
import com.suaoficina.fiscal.FiscalDocumentRepository;
import com.suaoficina.fiscal.FiscalDocumentStatus;
import com.suaoficina.fiscal.FiscalDocumentType;
import com.suaoficina.payment.PaymentMethod;
import com.suaoficina.product.*;
import com.suaoficina.shared.DatePeriod;
import com.suaoficina.shared.SortableFields;
import com.suaoficina.user.User;
import com.suaoficina.user.UserRepository;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.math.BigDecimal;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.*;
import java.util.stream.Stream;

@Service
@RequiredArgsConstructor
public class SaleService {
    private static final SortableFields SORTABLE_FIELDS = SortableFields.of("id", "createdAt", "status",
            "subtotalAmount", "discountAmount", "totalAmount");
    private final SaleRepository sales;
    private final FiscalDocumentRepository fiscalDocuments;
    private final ProductRepository products;
    private final StockMovementRepository movements;
    private final ClientRepository clients;
    private final UserRepository users;
    private final AuditLogger auditLogger;
    private final ObjectMapper objectMapper;
    private final Clock clock;

    public record Registration(SaleResponse sale, boolean replay) {}

    @Transactional
    public Registration create(SaleRequest request, User currentUser, String key) {
        if (key != null && !key.matches("[A-Za-z0-9_-]{1,64}")) {
            throw new BusinessException("Chave de idempotência inválida");
        }
        User user = lockUser(currentUser);
        String hash = key == null ? null : requestHash(request);
        if (key != null) {
            var existing = sales.findByUserIdAndIdempotencyKey(user.getId(), key);
            if (existing.isPresent()) {
                Sale sale = existing.get();
                if (!hash.equals(sale.getRequestHash())) {
                    throw new IdempotencyConflictException();
                }
                return new Registration(SaleResponse.fromEntity(sale), true);
            }
        }

        Sale sale = new Sale();
        sale.setUser(user);
        sale.setCreatedAt(now());
        sale.setIdempotencyKey(key);
        sale.setRequestHash(hash);
        sale.setNotes(request.notes());
        if (request.clientId() != null) {
            sale.setClient(clients.findById(request.clientId())
                    .orElseThrow(() -> new ResourceNotFoundException("Cliente", request.clientId())));
        } else {
            sale.setCustomerName(request.customerName());
        }

        var locked = lockProducts(request.items().stream().map(SaleRequest.Item::productId));
        for (var item : request.items()) {
            Product product = locked.get(item.productId());
            if (!product.getActive()) {
                throw new BusinessException("Produto inativo");
            }
            BigDecimal price = product.getSalePrice();
            sale.getItems().add(SaleItem.builder().sale(sale).product(product).description(product.getName())
                    .unitPrice(price).quantity(item.quantity())
                    .lineTotal(price.multiply(BigDecimal.valueOf(item.quantity()))).build());
        }
        calculateTotals(sale, request);
        for (var payment : request.payments()) {
            if (payment.method() == PaymentMethod.CARD) {
                throw new BusinessException("Informe cartão de crédito ou débito");
            }
            sale.getPayments().add(SalePayment.builder().sale(sale).method(payment.method())
                    .amount(payment.amount().setScale(2)).paidAt(sale.getCreatedAt()).build());
        }
        BigDecimal paid = sale.getPayments().stream().map(SalePayment::getAmount)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        if (paid.compareTo(sale.getTotalAmount()) != 0) {
            throw new BusinessException("A soma dos pagamentos deve ser igual ao total da venda");
        }

        sales.save(sale);
        for (SaleItem item : sale.getItems()) {
            moveStock(sale, item, user, MovementType.OUT, "Venda de balcão #" + sale.getId(), sale.getCreatedAt());
        }
        auditLogger.event("SALE_CREATED", user.getId(), "saleId", sale.getId(), "totalAmount", sale.getTotalAmount());
        return new Registration(SaleResponse.fromEntity(sale), false);
    }

    @Transactional
    public SaleResponse cancel(Long id, SaleCancellationRequest request, User currentUser) {
        User user = lockUser(currentUser);
        Sale sale = sales.findByIdWithLock(id).orElseThrow(() -> saleNotFound(id));
        if (sale.getStatus() == SaleStatus.CANCELLED) {
            throw new BusinessException("Venda já cancelada");
        }
        if (fiscalDocuments.existsBySaleIdAndTypeAndStatus(id, FiscalDocumentType.NFE, FiscalDocumentStatus.AUTHORIZED_SIMULATED)) {
            throw new BusinessException("Cancele a nota fiscal antes de cancelar a venda");
        }
        lockProducts(sale.getItems().stream().map(item -> item.getProduct().getId()));
        LocalDateTime now = now();
        for (SaleItem item : sale.getItems()) {
            moveStock(sale, item, user, MovementType.IN, "Cancelamento da venda #" + id, now);
        }
        sale.setStatus(SaleStatus.CANCELLED);
        sale.setCancelledAt(now);
        sale.setCancelledBy(user);
        sale.setCancellationReason(request.reason());
        for (SalePayment payment : sale.getPayments()) {
            payment.setReversedAt(now);
            payment.setReversalReason(request.reason());
        }
        auditLogger.event("SALE_CANCELLED", user.getId(), "saleId", id);
        return SaleResponse.fromEntity(sale);
    }

    @Transactional(readOnly = true)
    public SaleResponse findById(Long id) {
        return findById(id, false);
    }

    @Transactional(readOnly = true)
    public SaleResponse findById(Long id, boolean admin) {
        Sale sale = sales.findById(id).orElseThrow(() -> saleNotFound(id));
        var summaries = admin ? fiscalDocuments.findAllBySaleIdOrderByIssuedAtDescIdDesc(id).stream()
                .map(SaleResponse.FiscalSummary::from).toList() : null;
        return SaleResponse.fromEntity(sale, summaries);
    }

    @Transactional(readOnly = true)
    public Page<SaleResponse> findAll(SaleStatus status, Long clientId, String search,
            LocalDate createdFrom, LocalDate createdTo, Pageable pageable) {
        DatePeriod period = DatePeriod.of(createdFrom, createdTo, "criação");
        String term = Objects.requireNonNullElse(search, "").trim().toLowerCase(Locale.ROOT);
        return sales.search(status, clientId, period.start(), period.endExclusive(), term, SORTABLE_FIELDS.apply(pageable))
                .map(SaleResponse::fromEntity);
    }

    private void calculateTotals(Sale sale, SaleRequest request) {
        BigDecimal subtotal = sale.getItems().stream().map(SaleItem::getLineTotal)
                .reduce(BigDecimal.ZERO, BigDecimal::add).setScale(2);
        BigDecimal discount = Objects.requireNonNullElse(request.discountAmount(), BigDecimal.ZERO).setScale(2);
        if (discount.compareTo(subtotal) > 0) {
            throw new BusinessException("Desconto (R$ " + discount + ") não pode ser maior que o subtotal da venda (R$ " + subtotal + ")");
        }
        BigDecimal total = subtotal.subtract(discount);
        if (total.signum() <= 0) {
            throw new BusinessException("O total da venda deve ser maior que zero");
        }
        if (subtotal.precision() > 19) {
            throw new BusinessException("Valor da venda excede o limite permitido");
        }
        sale.setSubtotalAmount(subtotal);
        sale.setDiscountAmount(discount);
        sale.setTotalAmount(total);
    }

    private Map<Long, Product> lockProducts(Stream<Long> ids) {
        Map<Long, Product> locked = new HashMap<>();
        ids.distinct().sorted().forEach(id -> locked.put(id, products.findByIdWithLock(id)
                .orElseThrow(() -> new ResourceNotFoundException("Produto", id))));
        return locked;
    }

    private void moveStock(Sale sale, SaleItem item, User user, MovementType type, String reason, LocalDateTime now) {
        Product product = item.getProduct();
        int previous = product.getStockQuantity();
        int quantity = item.getQuantity();
        if (type == MovementType.OUT && previous < quantity) {
            throw new InsufficientStockException(previous);
        }
        int updated;
        try {
            updated = type == MovementType.OUT ? Math.subtractExact(previous, quantity) : Math.addExact(previous, quantity);
        } catch (ArithmeticException ex) {
            throw new BusinessException("Quantidade resultante excede o limite permitido");
        }
        product.setStockQuantity(updated);
        movements.save(StockMovement.builder().product(product).sale(sale).user(user).type(type)
                .quantity(quantity).previousQuantity(previous).newQuantity(updated)
                .costPriceBefore(product.getCostPrice()).costPriceAfter(product.getCostPrice())
                .reason(reason).createdAt(now).build());
    }

    private User lockUser(User currentUser) {
        return users.lockById(currentUser.getId())
                .orElseThrow(() -> new ResourceNotFoundException("Usuário", currentUser.getId()));
    }

    private LocalDateTime now() {
        return LocalDateTime.now(clock).truncatedTo(ChronoUnit.MICROS);
    }

    private ResourceNotFoundException saleNotFound(Long id) {
        return new ResourceNotFoundException("Venda não encontrada com id: " + id);
    }

    private String requestHash(SaleRequest request) {
        var payments = request.payments().stream()
                .map(payment -> new SaleRequest.Payment(payment.method(), payment.amount().setScale(2))).toList();
        var normalized = new SaleRequest(request.clientId(), request.customerName(),
                Objects.requireNonNullElse(request.discountAmount(), BigDecimal.ZERO).setScale(2),
                request.notes(), request.items(), payments);
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest(objectMapper.writeValueAsBytes(normalized)));
        } catch (NoSuchAlgorithmException | JsonProcessingException ex) {
            throw new IllegalStateException(ex);
        }
    }
}
