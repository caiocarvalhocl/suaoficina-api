package com.suaoficina.workshop;

import com.suaoficina.fiscal.TaxRegime;
import java.math.BigDecimal;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.Check;

@Entity
@Table(name = "workshop_settings")
@Check(name = "chk_workshop_settings_singleton", constraints = "id = 1")
@Getter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class WorkshopSettings {

    public static final Long ID = 1L;

    @Id
    private Long id;

    @Column(name = "legal_name", length = 120)
    private String legalName;

    @Column(name = "state_registration", length = 14)
    private String stateRegistration;

    @Column(name = "municipal_registration", length = 15)
    private String municipalRegistration;

    @jakarta.persistence.Enumerated(jakarta.persistence.EnumType.STRING)
    @Column(name = "tax_regime", length = 32)
    private TaxRegime taxRegime;

    @Column(name = "mei", nullable = false, columnDefinition = "boolean default false")
    @Builder.Default
    private Boolean mei = false;

    @Column(name = "cnae", length = 7)
    private String cnae;

    @Column(name = "service_code", length = 5)
    private String serviceCode;

    @Column(name = "iss_rate", precision = 5, scale = 4)
    private BigDecimal issRate;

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

    @Column(name = "zip_code", length = 8)
    private String zipCode;

    @Column(name = "default_cfop", length = 4)
    private String defaultCfop;

    @Column(nullable = false, length = 120)
    private String name;

    @Column(length = 14)
    private String document;

    @Column(length = 20)
    private String phone;

    @Column(length = 120)
    private String email;

    @Column(length = 200)
    private String address;

    @Column(length = 80)
    private String city;

    @Column(length = 2)
    private String state;
}
