package com.suaoficina.client;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;

class ClientRequestTest {

    @ParameterizedTest
    @CsvSource({
            "12345678909, 123.456.789-09",
            "123.456.789-09, 123.456.789-09",
            "' 123 456 789 09 ', 123.456.789-09",
            "12345678000195, 12.345.678/0001-95",
            "12.345.678/0001-95, 12.345.678/0001-95",
            "12abc34501de35, 12.ABC.345/01DE-35",
            "12.ABC.345/01DE-35, 12.ABC.345/01DE-35"
    })
    @DisplayName("deve gravar CPF e CNPJ no formato pontuado")
    void shouldFormatDocument(String typed, String stored) {
        assertThat(normalize(typed)).isEqualTo(stored);
    }

    @ParameterizedTest
    @ValueSource(strings = { "1234567890", "123456789012", "abc.def.ghi-jk", "12ABC34501DEXX", "RG 12.345" })
    @DisplayName("deve manter como digitado o que não é CPF nem CNPJ")
    void shouldKeepOtherValuesAsTyped(String typed) {
        assertThat(normalize(typed)).isEqualTo(typed);
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = { "   " })
    @DisplayName("deve converter documento em branco em nulo")
    void shouldConvertBlankToNull(String typed) {
        assertThat(normalize(typed)).isNull();
    }

    private String normalize(String documentNumber) {
        return ClientRequest.builder().name("Cliente").documentNumber(documentNumber).build().documentNumber();
    }
}
