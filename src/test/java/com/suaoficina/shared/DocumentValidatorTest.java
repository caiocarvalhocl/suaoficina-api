package com.suaoficina.shared;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

import static com.suaoficina.shared.TestDocuments.*;
import static org.assertj.core.api.Assertions.assertThat;

class DocumentValidatorTest {

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {CPF, MASKED_CPF, CNPJ, MASKED_CNPJ, ALPHANUMERIC_CNPJ,
            MASKED_ALPHANUMERIC_CNPJ, "12abc34501de35", "12.abc.345/01de-35", "   "})
    void shouldAcceptValidOrOptionalDocument(String document) {
        assertThat(DocumentValidator.isValid(document)).isTrue();
    }

    @ParameterizedTest
    @ValueSource(strings = {"12ABC34501DE", "AB12CD34EF56", "ZZZZZZZZ0001", "123456780001"})
    void shouldAcceptCheckDigitsCalculatedByReference(String base) {
        String document = referenceCnpj(base);
        assertThat(DocumentValidator.isValid(document)).isTrue();
        assertThat(DocumentValidator.isValid(document.substring(0, 13) + ((document.charAt(13) - '0' + 1) % 10)))
                .isFalse();
    }

    @Test
    void shouldRejectRepeatedBaseEvenWithCorrectCheckDigits() {
        assertThat(referenceCnpj("AAAAAAAAAAAA")).isEqualTo("AAAAAAAAAAAA45");
        assertThat(DocumentValidator.isValid(referenceCnpj("AAAAAAAAAAAA"))).isFalse();
        assertThat(DocumentValidator.isValid(referenceCnpj("111111111111"))).isFalse();
    }

    private String referenceCnpj(String base) {
        String first = base + referenceDigit(base, new int[]{5, 4, 3, 2, 9, 8, 7, 6, 5, 4, 3, 2});
        return first + referenceDigit(first, new int[]{6, 5, 4, 3, 2, 9, 8, 7, 6, 5, 4, 3, 2});
    }

    private int referenceDigit(String value, int[] weights) {
        int sum = 0;
        for (int i = 0; i < weights.length; i++) {
            sum += (value.charAt(i) - 48) * weights[i];
        }
        int digit = 11 - sum % 11;
        return digit >= 10 ? 0 : digit;
    }

    @ParameterizedTest
    @ValueSource(strings = {"12345678919", "12345678900", "12345678000185", "12345678000196",
            "1234567890", "123456789012345", "00000000000", "11111111111", "00000000000000",
            "11111111111111", "12ABC34501DE36", "12ABC34501DE3A", "12ABC34501DEA5",
            "A2345678909", "AAAAAAAAAAAA45", "aaaaaaaaaaaa45", "abc", "..."})
    void shouldRejectInvalidDocument(String document) {
        assertThat(DocumentValidator.isValid(document)).isFalse();
    }
}
