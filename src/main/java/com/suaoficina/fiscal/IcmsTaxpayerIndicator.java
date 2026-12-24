package com.suaoficina.fiscal;

import com.fasterxml.jackson.annotation.JsonCreator;
import lombok.Getter;
import lombok.RequiredArgsConstructor;

@Getter
@RequiredArgsConstructor
public enum IcmsTaxpayerIndicator {
    CONTRIBUINTE(1),
    ISENTO(2),
    NAO_CONTRIBUINTE(9);

    private final int code;

    @JsonCreator
    public static IcmsTaxpayerIndicator fromValue(String value) {
        String normalized = FiscalText.trim(value);
        return normalized == null ? null : valueOf(normalized);
    }
}
