package com.suaoficina.serviceorder;

import com.suaoficina.product.Product;
import com.suaoficina.shared.BaseEntity;
import jakarta.persistence.*;
import lombok.*;
import java.math.BigDecimal;

@Entity
@Table(name = "service_order_items")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class ServiceOrderItem extends BaseEntity {
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "service_order_id", nullable = false)
    private ServiceOrder serviceOrder;
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 10)
    private ServiceOrderItemType type;
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "product_id")
    private Product product;
    @Column(name = "service_catalog_id")
    private Long serviceCatalogId;
    @Column(nullable = false, length = 255)
    private String description;
    @Column(nullable = false)
    @Builder.Default
    private Integer quantity = 1;
    @Column(name = "unit_price", precision = 10, scale = 2, nullable = false)
    private BigDecimal unitPrice;
    @Column(name = "total_price", precision = 10, scale = 2, nullable = false)
    private BigDecimal totalPrice;
    @Column(name = "unit_cost", precision = 10, scale = 2)
    private BigDecimal unitCost;
    @Column(name = "pending_approval", nullable = false)
    private boolean pendingApproval;

    public ItemCostStatus costStatus() {
        if (type != ServiceOrderItemType.PART || product == null) {
            return ItemCostStatus.NOT_APPLICABLE;
        }
        return unitCost == null ? ItemCostStatus.UNKNOWN : ItemCostStatus.KNOWN;
    }

    public BigDecimal totalCost() {
        return unitCost == null ? null : unitCost.multiply(BigDecimal.valueOf(quantity));
    }

    @PrePersist
    @PreUpdate
    public void calculateTotal() {
        this.totalPrice = this.unitPrice.multiply(BigDecimal.valueOf(this.quantity));
    }
}
