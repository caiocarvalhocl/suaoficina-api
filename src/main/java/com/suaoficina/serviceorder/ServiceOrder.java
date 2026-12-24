package com.suaoficina.serviceorder;

import com.suaoficina.client.Client;
import com.suaoficina.shared.BaseEntity;
import com.suaoficina.user.User;
import com.suaoficina.vehicle.Vehicle;
import lombok.*;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.OneToMany;
import jakarta.persistence.Table;

@Entity
@Table(name = "service_orders")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class ServiceOrder extends BaseEntity {
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "client_id", nullable = false)
    private Client client;
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "vehicle_id", nullable = false)
    private Vehicle vehicle;
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "user_id", nullable = false)
    private User user;
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "responsible_id")
    private User responsible;
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    @Builder.Default
    private ServiceOrderStatus status = ServiceOrderStatus.QUOTE;
    @Column(name = "entry_mileage")
    private Integer entryMileage;
    @Column(name = "services_amount", precision = 10, scale = 2)
    @Builder.Default
    private BigDecimal servicesAmount = BigDecimal.ZERO;
    @Column(name = "parts_amount", precision = 10, scale = 2)
    @Builder.Default
    private BigDecimal partsAmount = BigDecimal.ZERO;
    @Column(name = "discount_amount", precision = 10, scale = 2)
    @Builder.Default
    private BigDecimal discountAmount = BigDecimal.ZERO;
    @Column(name = "total_amount", precision = 10, scale = 2)
    @Builder.Default
    private BigDecimal totalAmount = BigDecimal.ZERO;
    @Column(columnDefinition = "TEXT")
    private String notes;
    @Column(name = "completed_at")
    private LocalDateTime completedAt;
    @org.hibernate.annotations.Formula("(select max(n.sent_at) from service_order_notifications n where n.service_order_id = id and n.type = 'ORDER_COMPLETED' and n.status = 'SENT')")
    private LocalDateTime completionNotifiedAt;
    @Column(name = "approved_at")
    private LocalDateTime approvedAt;
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "approved_by_user_id")
    private User approvedBy;
    @Column(name = "approved_total", precision = 10, scale = 2)
    private BigDecimal approvedTotal;
    @OneToMany(mappedBy = "serviceOrder", cascade = CascadeType.ALL, orphanRemoval = true)
    @Builder.Default
    private List<ServiceOrderItem> items = new ArrayList<>();

    @Column(length = 1000)
    private String reportedProblem;
    @Enumerated(EnumType.STRING)
    @Column(length = 20)
    private FuelLevel fuelLevel;
    @Column(length = 255)
    private String accessories;
    @Column
    private LocalDateTime expectedDeliveryAt;
    @Column
    private Integer warrantyDays;
    @Column(length = 1000)
    private String warrantyTerms;

    @Column(precision = 5, scale = 2)
    private BigDecimal commissionPercent;

    @Column(nullable = false)
    private boolean commissionSnapshotted;

    public boolean acceptsPayments() {
        return status == ServiceOrderStatus.COMPLETED || (isApproved()
                && (status == ServiceOrderStatus.OPEN || status == ServiceOrderStatus.IN_PROGRESS
                || status == ServiceOrderStatus.WAITING_PARTS));
    }

    public BigDecimal payableTotal() {
        if (!hasPendingAddendum()) {
            return totalAmount;
        }
        BigDecimal netApproved = totalAmount.subtract(pendingAddendumTotal()).max(BigDecimal.ZERO);
        return approvedTotal == null ? netApproved : approvedTotal.min(netApproved);
    }

    public boolean isApproved() {
        return approvedAt != null;
    }

    public void approve(User approver, LocalDateTime when) {
        this.approvedBy = approver;
        this.approvedAt = when;
        this.approvedTotal = totalAmount;
        this.status = ServiceOrderStatus.OPEN;
    }

    public boolean hasPendingAddendum() {
        return items.stream().anyMatch(ServiceOrderItem::isPendingApproval);
    }

    public boolean canDecideAddendum() {
        return isApproved() && hasPendingAddendum()
                && (status == ServiceOrderStatus.OPEN || status == ServiceOrderStatus.IN_PROGRESS
                || status == ServiceOrderStatus.WAITING_PARTS);
    }

    public BigDecimal pendingAddendumTotal() {
        return items.stream()
                .filter(ServiceOrderItem::isPendingApproval)
                .map(ServiceOrderItem::getTotalPrice)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    public BigDecimal knownCostAmount() {
        return items.stream()
                .map(ServiceOrderItem::totalCost)
                .filter(Objects::nonNull)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    public int unknownCostItemCount() {
        return (int) items.stream()
                .filter(item -> item.costStatus() == ItemCostStatus.UNKNOWN)
                .count();
    }

    public BigDecimal marginAmount() {
        return totalAmount.subtract(knownCostAmount());
    }
}
