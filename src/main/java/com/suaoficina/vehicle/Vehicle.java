package com.suaoficina.vehicle;

import com.suaoficina.client.Client;
import com.suaoficina.serviceorder.ServiceOrder;
import com.suaoficina.shared.BaseEntity;
import lombok.*;

import java.util.ArrayList;
import java.util.List;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.OneToMany;
import jakarta.persistence.Table;

@Entity
@Table(name = "vehicles")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class Vehicle extends BaseEntity {

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "client_id", nullable = false)
    private Client client;

    @Column(name = "license_plate", nullable = false, length = 10, unique = true)
    private String licensePlate;

    @Column(nullable = false, length = 50)
    private String brand;

    @Column(nullable = false, length = 50)
    private String model;

    // Backtick-quoted: `year` is a reserved word in H2 (used by the test profile),
    // which otherwise fails schema creation silently (logged as a WARN, not fatal).
    @Column(name = "`year`", length = 4)
    private String year;

    @Column(length = 30)
    private String color;

    @Column(name = "chassis_number", length = 30, unique = true)
    private String chassisNumber;

    @Column(name = "current_mileage")
    private Integer currentMileage;

    @Column(name = "revision_interval_months")
    private Integer revisionIntervalMonths;

    @Column(name = "revision_interval_km")
    private Integer revisionIntervalKm;

    @Column(columnDefinition = "TEXT")
    private String notes;

    @Column(nullable = false)
    @Builder.Default
    private Boolean active = true;

    @OneToMany(mappedBy = "vehicle")
    @Builder.Default
    private List<ServiceOrder> serviceOrders = new ArrayList<>();
}
