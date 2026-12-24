package com.suaoficina.client;

import com.suaoficina.fiscal.*;

import com.suaoficina.shared.DocumentValidator;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Builder;

@Builder(toBuilder = true)
public record ClientRequest(
        @NotBlank(message = "Nome é obrigatório") @Size(max = 150, message = "Nome deve ter no máximo 150 caracteres") String name,
        @Schema(description = "Optional CPF (11 digits) or CNPJ (12 alphanumeric characters and 2 numeric check digits), with valid check digits for new or changed documents. Formatting separators are accepted.")
        @Size(max = 18, message = "Documento deve ter no máximo 18 caracteres") String documentNumber,
        @Size(max = 20, message = "Telefone deve ter no máximo 20 caracteres") String phone,
        @Email(message = "E-mail inválido") @Size(max = 150, message = "E-mail deve ter no máximo 150 caracteres") String email,
        @Size(max = 255, message = "Endereço deve ter no máximo 255 caracteres") String address,
        @Size(max = 100, message = "Cidade deve ter no máximo 100 caracteres") String city,
        @Size(max = 2, message = "Estado deve ter no máximo 2 caracteres") String state,
        @ZipCode String zipCode,
        @Size(max = 2000, message = "Observações devem ter no máximo 2000 caracteres") String notes, Boolean emailNotifications,
        @StateRegistration String stateRegistration,
        IcmsTaxpayerIndicator icmsTaxpayerIndicator,
        @Size(max = 80, message = "Logradouro deve ter no máximo 80 caracteres") String street,
        @Size(max = 10, message = "Número deve ter no máximo 10 caracteres") String number,
        @Size(max = 60, message = "Complemento deve ter no máximo 60 caracteres") String complement,
        @Size(max = 60, message = "Bairro deve ter no máximo 60 caracteres") String district,
        @CityCode String cityCode) {

    public ClientRequest {
        stateRegistration = FiscalText.trim(stateRegistration);
        street = FiscalText.trim(street);
        number = FiscalText.trim(number);
        complement = FiscalText.trim(complement);
        district = FiscalText.trim(district);
        cityCode = FiscalText.trim(cityCode);
        zipCode = FiscalText.zipCode(zipCode);
        documentNumber = normalizeDocument(documentNumber);
    }

    public static String normalizeDocument(String document) {
        if (document == null || document.isBlank()) {
            return null;
        }
        String characters = DocumentValidator.normalizeCharacters(document);
        if (characters.matches("\\d{11}")) {
            return characters.replaceFirst("(.{3})(.{3})(.{3})(.{2})", "$1.$2.$3-$4");
        }
        if (characters.matches("[A-Z0-9]{12}\\d{2}")) {
            return characters.replaceFirst("(.{2})(.{3})(.{3})(.{4})(.{2})", "$1.$2.$3/$4-$5");
        }
        return document;
    }
}
