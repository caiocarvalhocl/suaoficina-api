package com.suaoficina.serviceorder;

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
@Table(name = "service_order_cancellation_requests")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class ServiceOrderCancellationRequest extends BaseEntity {
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "service_order_id", nullable = false)
    private ServiceOrder serviceOrder;
    @Column(nullable = false, length = 255)
    private String reason;
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "requested_by_user_id", nullable = false)
    private User requestedBy;
    @Column(name = "requested_at", nullable = false)
    private LocalDateTime requestedAt;
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 10)
    @Builder.Default
    private ServiceOrderCancellationRequestStatus status = ServiceOrderCancellationRequestStatus.PENDING;
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "decided_by_user_id")
    private User decidedBy;
    @Column(name = "decided_at")
    private LocalDateTime decidedAt;
    @Column(name = "decision_reason", length = 255)
    private String decisionReason;

    public boolean isPending() {
        return status == ServiceOrderCancellationRequestStatus.PENDING;
    }

    public void approve(User decider, LocalDateTime when) {
        close(ServiceOrderCancellationRequestStatus.APPROVED, decider, when, null);
    }

    public void deny(User decider, LocalDateTime when, String decisionReason) {
        close(ServiceOrderCancellationRequestStatus.DENIED, decider, when, decisionReason);
    }

    public void closeAutomatically(LocalDateTime when, String decisionReason) {
        close(ServiceOrderCancellationRequestStatus.DENIED, null, when, decisionReason);
    }

    private void close(ServiceOrderCancellationRequestStatus newStatus, User decider, LocalDateTime when,
            String decisionReason) {
        this.status = newStatus;
        this.decidedBy = decider;
        this.decidedAt = when;
        this.decisionReason = decisionReason;
    }
}
