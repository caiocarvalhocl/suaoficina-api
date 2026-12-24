package com.suaoficina.sale;

import com.suaoficina.payment.PaymentMethod;
import com.suaoficina.fiscal.FiscalDocument;
import com.suaoficina.fiscal.FiscalDocumentType;
import com.suaoficina.fiscal.FiscalDocumentStatus;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

public record SaleResponse(Long id, SaleStatus status, Long clientId, String clientName, String customerName,
        BigDecimal discountAmount, BigDecimal subtotalAmount, BigDecimal totalAmount, String notes,
        Long userId, String userName, LocalDateTime createdAt, LocalDateTime cancelledAt,
        Long cancelledBy, String cancelledByName, String cancellationReason, boolean cancelled,
        List<Item> items, List<Payment> payments, List<FiscalSummary> fiscalDocuments) {

    public record Item(Long id, Long productId, String description, BigDecimal unitPrice, Integer quantity,
            BigDecimal lineTotal) {}

    public record Payment(Long id, PaymentMethod method, BigDecimal amount, LocalDateTime paidAt,
            LocalDateTime reversedAt, String reversalReason, boolean reversed) {}

    public record FiscalSummary(Long id, FiscalDocumentType type, long number, int series,
            FiscalDocumentStatus status, LocalDateTime issuedAt) {
        static FiscalSummary from(FiscalDocument document) {
            return new FiscalSummary(document.getId(), document.getType(), document.getNumber(),
                    document.getSeries(), document.getStatus(), document.getIssuedAt());
        }
    }

    public static SaleResponse fromEntity(Sale sale) {
        return fromEntity(sale, null);
    }

    public static SaleResponse fromEntity(Sale sale, List<FiscalSummary> fiscalDocuments) {
        var client = sale.getClient();
        var cancelledBy = sale.getCancelledBy();
        return new SaleResponse(sale.getId(), sale.getStatus(), client == null ? null : client.getId(),
                client == null ? null : client.getName(), sale.getCustomerName(), sale.getDiscountAmount(),
                sale.getSubtotalAmount(), sale.getTotalAmount(), sale.getNotes(), sale.getUser().getId(),
                sale.getUser().getName(), sale.getCreatedAt(), sale.getCancelledAt(),
                cancelledBy == null ? null : cancelledBy.getId(), cancelledBy == null ? null : cancelledBy.getName(),
                sale.getCancellationReason(), sale.getStatus() == SaleStatus.CANCELLED,
                sale.getItems().stream().map(item -> new Item(item.getId(), item.getProduct().getId(),
                        item.getDescription(), item.getUnitPrice(), item.getQuantity(), item.getLineTotal())).toList(),
                sale.getPayments().stream().map(payment -> new Payment(payment.getId(), payment.getMethod(),
                        payment.getAmount(), payment.getPaidAt(), payment.getReversedAt(), payment.getReversalReason(),
                        payment.getReversedAt() != null)).toList(), fiscalDocuments);
    }
}
