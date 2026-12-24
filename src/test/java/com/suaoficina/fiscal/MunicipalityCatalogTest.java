package com.suaoficina.fiscal;

import com.suaoficina.exception.BusinessException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class MunicipalityCatalogTest {

    private final MunicipalityCatalog catalog = new MunicipalityCatalog();

    @ParameterizedTest
    @CsvSource({"4314902, true", "3550308, true", "0000000, false", "431490, false"})
    void shouldCheckOfficialCodes(String code, boolean exists) {
        assertThat(catalog.exists(code)).isEqualTo(exists);
    }

    @Test
    void shouldFindByStateAndUnaccentedName() {
        assertThat(catalog.nameOf("3550308")).isEqualTo("São Paulo");
        assertThat(catalog.stateOf("3550308")).isEqualTo("SP");
        assertThat(catalog.search("SP", "SAO PAULO", 20))
                .extracting(MunicipalityCatalog.Municipality::code).contains("3550308");
        assertThat(catalog.search("RS", "porto", 50))
                .allMatch(municipality -> municipality.state().equals("RS"));
        assertThat(catalog.search("RS", "", 1)).hasSize(1);
        assertThatThrownBy(() -> catalog.search("RS", "", 51)).isInstanceOf(BusinessException.class);
        assertThatThrownBy(() -> catalog.search("XX", "", 20)).isInstanceOf(BusinessException.class);
        assertThatThrownBy(() -> catalog.validate("3550308", "RS"))
                .hasMessage("Município não pertence à UF informada");
    }
}
