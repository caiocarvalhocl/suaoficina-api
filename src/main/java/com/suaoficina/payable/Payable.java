package com.suaoficina.payable;

import com.suaoficina.payment.PaymentMethod;
import com.suaoficina.shared.BaseEntity;
import com.suaoficina.supplier.Supplier;
import com.suaoficina.user.User;
import jakarta.persistence.*;
import lombok.*;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

@Entity
@Table(name = "payables")
@Getter
@Setter
@NoArgsConstructor
public class Payable extends BaseEntity {
    @Column(nullable = false, length = 160)
    private String description;
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "supplier_id")
    private Supplier supplier;
    @Column(nullable = false, precision = 10, scale = 2)
    private BigDecimal amount;
    @Column(nullable = false)
    private LocalDate dueDate;
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private PayableStatus status = PayableStatus.OPEN;
    private LocalDateTime paidAt;
    @Column(precision = 10, scale = 2)
    private BigDecimal paidAmount;
    @Enumerated(EnumType.STRING)
    @Column(length = 20)
    private PaymentMethod paymentMethod;
    @Column(length = 500)
    private String notes;
    @Column(length = 60)
    private String invoiceNumber;
    @Column(length = 500)
    private String cancellationReason;
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "user_id", nullable = false)
    private User user;

    public boolean isOverdue(LocalDate today) {
        return status == PayableStatus.OPEN && dueDate.isBefore(today);
    }
}
