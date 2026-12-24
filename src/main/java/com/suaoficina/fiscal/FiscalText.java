package com.suaoficina.fiscal;

import java.util.Locale;

public final class FiscalText {

    private FiscalText() {
    }

    public static String trim(String value) {
        return value == null || value.isBlank() ? null : value.strip();
    }

    public static String upper(String value) {
        String trimmed = trim(value);
        return trimmed == null ? null : trimmed.toUpperCase(Locale.ROOT);
    }

    public static String zipCode(String value) {
        String trimmed = trim(value);
        return trimmed != null && trimmed.matches("[0-9]{5}-[0-9]{3}") ? trimmed.replace("-", "") : trimmed;
    }

    public static String ncm(String value) {
        String trimmed = trim(value);
        return trimmed != null && trimmed.matches("[0-9]{4}[.][0-9]{2}[.][0-9]{2}") ? trimmed.replace(".", "") : trimmed;
    }
}
