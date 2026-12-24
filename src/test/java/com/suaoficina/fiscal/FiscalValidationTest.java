package com.suaoficina.fiscal;

import jakarta.validation.Validation;
import jakarta.validation.ValidatorFactory;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.assertj.core.api.Assertions.assertThat;

class FiscalValidationTest {

    private static final ValidatorFactory FACTORY = Validation.buildDefaultValidatorFactory();

    record Fields(@ZipCode String zipCode, @StateRegistration String ie, @Ncm String ncm,
                  @Cfop String cfop, @Cnae String cnae, @ServiceCode String serviceCode, @CityCode String cityCode) {
    }

    @AfterAll
    static void closeFactory() {
        FACTORY.close();
    }

    @ParameterizedTest
    @CsvSource({
            "zipCode, 12345678, true", "zipCode, 1234567, false", "zipCode, 123456789, false",
            "ie, 12, true", "ie, 12345678901234, true", "ie, ISENTO, true", "ie, 1, false", "ie, 12A, false",
            "ncm, 12345678, true", "ncm, 1234567, false", "ncm, 1234567A, false",
            "cfop, 1102, true", "cfop, 2102, true", "cfop, 3102, true", "cfop, 5102, true",
            "cfop, 6102, true", "cfop, 7102, true", "cfop, 4102, false", "cfop, 8102, false",
            "cnae, 4541206, true", "cnae, 454120, false", "cnae, 454120A, false",
            "serviceCode, 14.01, true", "serviceCode, 1401, false", "serviceCode, 1.01, false",
            "cityCode, 4314902, true", "cityCode, 431490, false", "cityCode, 431490A, false"
    })
    void shouldValidateFormats(String field, String value, boolean valid) {
        assertThat(FACTORY.getValidator().validateValue(Fields.class, field, value).isEmpty()).isEqualTo(valid);
        assertThat(FACTORY.getValidator().validateValue(Fields.class, field, null)).isEmpty();
    }

    @ParameterizedTest
    @CsvSource({"12345-678, 12345678", "1234.56.78, 12345678"})
    void shouldNormalizeMasks(String value, String expected) {
        String normalized = value.contains("-") ? FiscalText.zipCode(value) : FiscalText.ncm(value);
        assertThat(normalized).isEqualTo(expected);
    }
}
