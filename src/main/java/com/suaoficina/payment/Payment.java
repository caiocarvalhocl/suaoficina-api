package com.suaoficina.payment;

import com.suaoficina.serviceorder.ServiceOrder;
import com.suaoficina.shared.BaseEntity;
import com.suaoficina.user.User;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.math.BigDecimal;
import java.time.LocalDateTime;

@Entity
@Table(name = "payments")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class Payment extends BaseEntity {
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "service_order_id", nullable = false)
    private ServiceOrder serviceOrder;
    @Column(precision = 10, scale = 2, nullable = false)
    private BigDecimal amount;
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private PaymentMethod method;
    @Column(name = "paid_at", nullable = false)
    private LocalDateTime paidAt;
    @Column(name = "idempotency_key", length = 64)
    private String idempotencyKey;
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "user_id", nullable = false)
    private User user;
    @Column(name = "reversed_at")
    private LocalDateTime reversedAt;
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "reversed_by_user_id")
    private User reversedBy;
    @Column(name = "reversal_reason", length = 255)
    private String reversalReason;

    public boolean isReversed() {
        return reversedAt != null;
    }

    public void reverse(User user, String reason, LocalDateTime when) {
        this.reversedBy = user;
        this.reversalReason = reason;
        this.reversedAt = when;
    }
}
