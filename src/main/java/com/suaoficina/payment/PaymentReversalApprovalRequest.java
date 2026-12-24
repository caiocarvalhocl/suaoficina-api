package com.suaoficina.payment;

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

import java.time.LocalDateTime;

@Entity
@Table(name = "payment_reversal_requests")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class PaymentReversalApprovalRequest extends BaseEntity {
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "payment_id", nullable = false)
    private Payment payment;
    @Column(nullable = false, length = 255)
    private String reason;
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "requested_by_user_id", nullable = false)
    private User requestedBy;
    @Column(name = "requested_at", nullable = false)
    private LocalDateTime requestedAt;
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    @Builder.Default
    private PaymentReversalApprovalRequestStatus status = PaymentReversalApprovalRequestStatus.PENDING;
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "decided_by_user_id")
    private User decidedBy;
    @Column(name = "decided_at")
    private LocalDateTime decidedAt;
    @Column(name = "denial_reason", length = 255)
    private String denialReason;

    public boolean isPending() {
        return status == PaymentReversalApprovalRequestStatus.PENDING;
    }

    public void approve(User decider, LocalDateTime when) {
        close(PaymentReversalApprovalRequestStatus.APPROVED, decider, when, null);
    }

    public void deny(User decider, LocalDateTime when, String denialReason) {
        close(PaymentReversalApprovalRequestStatus.DENIED, decider, when, denialReason);
    }

    private void close(PaymentReversalApprovalRequestStatus newStatus, User decider, LocalDateTime when,
            String denialReason) {
        this.status = newStatus;
        this.decidedBy = decider;
        this.decidedAt = when;
        this.denialReason = denialReason;
    }
}
