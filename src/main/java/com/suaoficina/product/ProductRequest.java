package com.suaoficina.product;

import com.suaoficina.fiscal.*;

import jakarta.validation.constraints.*;

import java.math.BigDecimal;
import lombok.Builder;

@Builder(toBuilder = true)
public record ProductRequest(
        @NotBlank(message = "Nome é obrigatório") @Size(max = 150, message = "Nome deve ter no máximo 150 caracteres") String name,
        @Size(max = 500, message = "Descrição deve ter no máximo 500 caracteres") String description,
        @Size(max = 50, message = "Código de barras deve ter no máximo 50 caracteres") String barcode,
        Long categoryId,
        @DecimalMin(value = "0.00", message = "Preço de custo deve ser positivo") @Digits(integer = 8, fraction = 2, message = "Valor deve ter no máximo 2 casas decimais") BigDecimal costPrice,
        @NotNull(message = "Preço de venda é obrigatório") @DecimalMin(value = "0.01", message = "Preço de venda deve ser maior que zero") @Digits(integer = 8, fraction = 2, message = "Valor deve ter no máximo 2 casas decimais") BigDecimal salePrice,
        @NotNull(message = "Quantidade em estoque é obrigatória") @Min(value = 0, message = "Quantidade não pode ser negativa") @Max(value = 1_000_000, message = "Quantidade deve ser no máximo 1.000.000") Integer stockQuantity,
        @Min(value = 0, message = "Estoque mínimo não pode ser negativo") @Max(value = 1_000_000, message = "Quantidade deve ser no máximo 1.000.000") Integer minimumStock,
        @Size(max = 10, message = "Unidade deve ter no máximo 10 caracteres") String unit,
        @Ncm String ncm,
        @Pattern(regexp = "[0-9]{7}", message = "CEST deve ter 7 dígitos") String cest,
        @Min(value = 0, message = "Origem deve estar entre 0 e 8") @Max(value = 8, message = "Origem deve estar entre 0 e 8") Integer origin,
        @Cfop String cfop,
        @Pattern(regexp = "[0-9]{2,3}", message = "Código ICMS deve ter 2 ou 3 dígitos") String icmsCode,
        @Pattern(regexp = "[0-9]{2}", message = "CST PIS deve ter 2 dígitos") String pisCst,
        @Pattern(regexp = "[0-9]{2}", message = "CST COFINS deve ter 2 dígitos") String cofinsCst,
        @Size(max = 6, message = "Unidade comercial deve ter no máximo 6 caracteres") String commercialUnit) {

    public ProductRequest {
        ncm = FiscalText.ncm(ncm);
        cest = FiscalText.trim(cest);
        cfop = FiscalText.trim(cfop);
        icmsCode = FiscalText.trim(icmsCode);
        pisCst = FiscalText.trim(pisCst);
        cofinsCst = FiscalText.trim(cofinsCst);
        commercialUnit = FiscalText.upper(commercialUnit);
        barcode = barcode == null || barcode.isBlank() ? null : barcode;
        minimumStock = minimumStock == null ? 0 : minimumStock;
        unit = unit == null ? "UN" : unit;
    }
}
