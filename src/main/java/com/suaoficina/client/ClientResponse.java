package com.suaoficina.client;

import com.suaoficina.fiscal.IcmsTaxpayerIndicator;

import java.time.LocalDateTime;
import lombok.Builder;

@Builder
public record ClientResponse(
        Long id,
        String name,
        String documentNumber,
        String phone,
        String email,
        Boolean emailNotifications,
        String address,
        String city,
        String state,
        String zipCode,
        String notes,
        Boolean active,
        LocalDateTime createdAt,
        Integer totalVehicles,
        String stateRegistration,
        IcmsTaxpayerIndicator icmsTaxpayerIndicator,
        String street,
        String number,
        String complement,
        String district,
        String cityCode) {

    public static ClientResponse fromEntity(Client client) {
        return ClientResponse.builder()
                .id(client.getId()).name(client.getName()).documentNumber(client.getDocumentNumber())
                .phone(client.getPhone()).email(client.getEmail()).emailNotifications(client.getEmailNotifications()).address(client.getAddress())
                .city(client.getCity()).state(client.getState()).zipCode(client.getZipCode())
                .notes(client.getNotes()).active(client.getActive()).createdAt(client.getCreatedAt())
                .totalVehicles(client.getVehicles() != null ? client.getVehicles().size() : 0)
                .stateRegistration(client.getStateRegistration())
                .icmsTaxpayerIndicator(client.getIcmsTaxpayerIndicator())
                .street(client.getStreet())
                .number(client.getNumber())
                .complement(client.getComplement())
                .district(client.getDistrict())
                .cityCode(client.getCityCode())
                .build();
    }
}
