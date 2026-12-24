package com.suaoficina.shared;

import com.suaoficina.exception.BusinessException;

import java.util.Locale;

public final class DocumentValidator {

    private DocumentValidator() {
    }

    public static void validate(String document) {
        if (!isValid(document)) {
            throw new BusinessException("CPF ou CNPJ inválido");
        }
    }

    public static String normalizeCharacters(String document) {
        String characters = document.replaceAll("[./ -]", "");
        return characters.matches("[A-Za-z0-9]*") ? characters.toUpperCase(Locale.ROOT) : characters;
    }

    public static boolean isValid(String document) {
        if (document == null || document.isBlank()) {
            return true;
        }
        String characters = normalizeCharacters(document);
        if (!characters.matches("[0-9]{11}|[A-Z0-9]{12}[0-9]{2}") || characters.chars().distinct().count() == 1) {
            return false;
        }
        int baseLength = characters.length() - 2;
        boolean cnpj = characters.length() == 14;
        if (cnpj && characters.substring(0, baseLength).chars().distinct().count() == 1) {
            return false;
        }
        return checkDigit(characters, baseLength, cnpj) == characters.charAt(baseLength) - '0'
                && checkDigit(characters, baseLength + 1, cnpj) == characters.charAt(baseLength + 1) - '0';
    }

    public static int modulo11Digit(String characters) {
        return checkDigit(characters, characters.length(), true);
    }

    private static int checkDigit(String characters, int length, boolean cnpj) {
        int sum = 0;
        for (int i = 0; i < length; i++) {
            int position = length - 1 - i;
            int weight = cnpj ? position % 8 + 2 : position + 2;
            sum += (characters.charAt(i) - '0') * weight;
        }
        int remainder = sum % 11;
        return remainder < 2 ? 0 : 11 - remainder;
    }
}
