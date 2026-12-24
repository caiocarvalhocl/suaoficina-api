package com.suaoficina.workshop;

import com.suaoficina.fiscal.*;

import com.suaoficina.shared.DocumentValidator;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.*;
import java.math.BigDecimal;

public record WorkshopRequest(
        @NotBlank(message = "Nome é obrigatório")
        @Size(max = 120, message = "Nome deve ter no máximo 120 caracteres") String name,
        @Schema(description = "Optional CPF (11 digits) or CNPJ (12 alphanumeric characters and 2 numeric check digits), with valid check digits for new or changed documents. Formatting separators are removed.")
        @Pattern(regexp = "[0-9]{11}|[A-Z0-9]{12}[0-9]{2}", message = "CPF ou CNPJ inválido") @Size(max = 14) String document,
        @Size(max = 20, message = "Telefone deve ter no máximo 20 caracteres") String phone,
        @Email(message = "E-mail inválido")
        @Size(max = 120, message = "E-mail deve ter no máximo 120 caracteres") String email,
        @Size(max = 200, message = "Endereço deve ter no máximo 200 caracteres") String address,
        @Size(max = 60, message = "Cidade deve ter no máximo 60 caracteres") String city,
        @StateCode String state,
        @Size(max = 120, message = "Razão social deve ter no máximo 120 caracteres") String legalName,
        @StateRegistration String stateRegistration,
        @Pattern(regexp = "[A-Za-z0-9]{1,15}", message = "IM deve ter até 15 caracteres alfanuméricos") String municipalRegistration,
        TaxRegime taxRegime,
        Boolean mei,
        @Cnae String cnae,
        @ServiceCode String serviceCode,
        @DecimalMin(value = "0", message = "ISS deve estar entre 0 e 5") @DecimalMax(value = "5", message = "ISS deve estar entre 0 e 5") @Digits(integer = 1, fraction = 4, message = "ISS deve ter até 4 casas decimais") BigDecimal issRate,
        @Size(max = 80, message = "Logradouro deve ter no máximo 80 caracteres") String street,
        @Size(max = 10, message = "Número deve ter no máximo 10 caracteres") String number,
        @Size(max = 60, message = "Complemento deve ter no máximo 60 caracteres") String complement,
        @Size(max = 60, message = "Bairro deve ter no máximo 60 caracteres") String district,
        @CityCode String cityCode,
        @ZipCode String zipCode,
        @Cfop String defaultCfop) {

    public WorkshopRequest {
        legalName = FiscalText.trim(legalName);
        stateRegistration = FiscalText.trim(stateRegistration);
        municipalRegistration = FiscalText.trim(municipalRegistration);
        cnae = FiscalText.trim(cnae);
        serviceCode = FiscalText.trim(serviceCode);
        street = FiscalText.trim(street);
        number = FiscalText.trim(number);
        complement = FiscalText.trim(complement);
        district = FiscalText.trim(district);
        cityCode = FiscalText.trim(cityCode);
        zipCode = FiscalText.zipCode(zipCode);
        defaultCfop = FiscalText.trim(defaultCfop);
        mei = Boolean.TRUE.equals(mei);
        name = normalize(name);
        document = normalize(document);
        if (document != null) {
            document = DocumentValidator.normalizeCharacters(document);
        }
        phone = normalize(phone);
        email = normalize(email);
        address = normalize(address);
        city = normalize(city);
        state = normalize(state);
    }

    private static String normalize(String value) {
        return value == null || value.isBlank() ? null : value.strip();
    }
}
