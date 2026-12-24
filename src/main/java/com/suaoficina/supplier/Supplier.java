package com.suaoficina.supplier;

import com.suaoficina.shared.BaseEntity;
import jakarta.persistence.*;
import lombok.*;

@Entity
@Table(name = "suppliers")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class Supplier extends BaseEntity {
    @Column(nullable = false, length = 120)
    private String name;

    @Column(name = "name_key", nullable = false, length = 240)
    private String nameKey;

    @Column(length = 18, unique = true)
    private String document;

    @Column(length = 20)
    private String phone;

    @Column(length = 150)
    private String email;

    @Column(length = 500)
    private String notes;

    @Builder.Default
    @Column(nullable = false)
    private Boolean active = true;

    @PrePersist
    @PreUpdate
    public void normalizeName() {
        nameKey = normalizedName(name);
    }

    static String normalizedName(String name) {
        return name.strip().replaceAll("(?U)\\s+", "").toLowerCase(java.util.Locale.ROOT);
    }
}
