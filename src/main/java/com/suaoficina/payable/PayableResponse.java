package com.suaoficina.payable;

import com.suaoficina.payment.PaymentMethod;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

public record PayableResponse(Long id, String description, Long supplierId, BigDecimal amount,
        LocalDate dueDate, PayableStatus status, boolean overdue, LocalDateTime paidAt,
        BigDecimal paidAmount, PaymentMethod paymentMethod, String notes, String invoiceNumber,
        String cancellationReason, Long userId, LocalDateTime createdAt, LocalDateTime updatedAt) {

    public static PayableResponse fromEntity(Payable entity, LocalDate today) {
        return new PayableResponse(entity.getId(), entity.getDescription(),
                entity.getSupplier() == null ? null : entity.getSupplier().getId(), entity.getAmount(),
                entity.getDueDate(), entity.getStatus(), entity.isOverdue(today), entity.getPaidAt(),
                entity.getPaidAmount(), entity.getPaymentMethod(), entity.getNotes(), entity.getInvoiceNumber(),
                entity.getCancellationReason(), entity.getUser().getId(), entity.getCreatedAt(), entity.getUpdatedAt());
    }
}
