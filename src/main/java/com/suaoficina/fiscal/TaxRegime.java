package com.suaoficina.fiscal;

import com.fasterxml.jackson.annotation.JsonCreator;
import lombok.Getter;
import lombok.RequiredArgsConstructor;

@Getter
@RequiredArgsConstructor
public enum TaxRegime {
    SIMPLES_NACIONAL(1),
    SIMPLES_EXCESSO_SUBLIMITE(2),
    REGIME_NORMAL(3);

    private final int code;

    @JsonCreator
    public static TaxRegime fromValue(String value) {
        String normalized = FiscalText.trim(value);
        return normalized == null ? null : valueOf(normalized);
    }
}
