package com.suaoficina.servicecatalog;

import com.suaoficina.shared.BaseEntity;
import jakarta.persistence.*;
import lombok.*;
import java.math.BigDecimal;

@Entity
@Table(name = "service_catalog_items")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class ServiceCatalogItem extends BaseEntity {
    @Column(nullable = false, length = 120)
    private String name;

    @Column(name = "name_key", nullable = false, length = 240)
    private String nameKey;

    @Column(length = 255)
    private String description;

    @Column(name = "default_price", nullable = false, precision = 10, scale = 2)
    private BigDecimal defaultPrice;

    @Builder.Default
    @Column(nullable = false)
    private Boolean active = true;

    @PrePersist
    @PreUpdate
    public void normalizeName() {
        nameKey = normalizedName(name);
    }

    static String normalizedName(String name) {
        return name.strip().toLowerCase(java.util.Locale.ROOT);
    }
}
