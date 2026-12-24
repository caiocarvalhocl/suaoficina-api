package com.suaoficina.workshop;

import com.suaoficina.fiscal.TaxRegime;
import java.math.BigDecimal;

import com.fasterxml.jackson.annotation.JsonInclude;
import io.swagger.v3.oas.annotations.media.Schema;

@JsonInclude(JsonInclude.Include.ALWAYS)
public record WorkshopResponse(
        String name,
        String document,
        String phone,
        String email,
        String address,
        String city,
        String state,
        String legalName,
        String stateRegistration,
        String municipalRegistration,
        TaxRegime taxRegime,
        Boolean mei,
        String cnae,
        String serviceCode,
        BigDecimal issRate,
        String street,
        String number,
        String complement,
        String district,
        String cityCode,
        String zipCode,
        String defaultCfop,
        @Schema(accessMode = Schema.AccessMode.READ_ONLY) String fiscalEnvironment) {

    public static WorkshopResponse fromEntity(WorkshopSettings settings) {
        return new WorkshopResponse(settings.getName(), settings.getDocument(), settings.getPhone(),
                settings.getEmail(), settings.getAddress(), settings.getCity(), settings.getState(),
                settings.getLegalName(),
                settings.getStateRegistration(),
                settings.getMunicipalRegistration(),
                settings.getTaxRegime(),
                settings.getMei(),
                settings.getCnae(),
                settings.getServiceCode(),
                settings.getIssRate(),
                settings.getStreet(),
                settings.getNumber(),
                settings.getComplement(),
                settings.getDistrict(),
                settings.getCityCode(),
                settings.getZipCode(),
                settings.getDefaultCfop(), "SIMULACAO");
    }
}
