package com.suaoficina.client;

import com.suaoficina.fiscal.IcmsTaxpayerIndicator;

import com.suaoficina.serviceorder.ServiceOrder;
import com.suaoficina.shared.BaseEntity;
import com.suaoficina.vehicle.Vehicle;
import lombok.*;

import java.util.ArrayList;
import java.util.List;

import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.OneToMany;
import jakarta.persistence.Table;

@Entity
@Table(name = "clients")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class Client extends BaseEntity {

    @Column(name = "state_registration", length = 14)
    private String stateRegistration;

    @jakarta.persistence.Enumerated(jakarta.persistence.EnumType.STRING)
    @Column(name = "icms_taxpayer_indicator", length = 20)
    private IcmsTaxpayerIndicator icmsTaxpayerIndicator;

    @Column(name = "street", length = 80)
    private String street;

    @Column(name = "number", length = 10)
    private String number;

    @Column(name = "complement", length = 60)
    private String complement;

    @Column(name = "district", length = 60)
    private String district;

    @Column(name = "city_code", length = 7)
    private String cityCode;

    @Column(nullable = false, length = 150)
    private String name;

    @Column(name = "document_number", length = 18, unique = true)
    private String documentNumber;

    @Column(length = 20)
    private String phone;

    @Column(length = 150)
    private String email;

    @Column(nullable = false)
    @Builder.Default
    private Boolean emailNotifications = true;

    @Column(length = 255)
    private String address;

    @Column(length = 100)
    private String city;

    @Column(length = 2)
    private String state;

    @Column(name = "zip_code", length = 10)
    private String zipCode;

    @Column(columnDefinition = "TEXT")
    private String notes;

    @Column(nullable = false)
    @Builder.Default
    private Boolean active = true;

    @OneToMany(mappedBy = "client", cascade = CascadeType.ALL, orphanRemoval = true)
    @Builder.Default
    private List<Vehicle> vehicles = new ArrayList<>();

    @OneToMany(mappedBy = "client")
    @Builder.Default
    private List<ServiceOrder> serviceOrders = new ArrayList<>();
}
