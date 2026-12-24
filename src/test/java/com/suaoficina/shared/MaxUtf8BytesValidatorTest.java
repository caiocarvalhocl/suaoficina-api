package com.suaoficina.shared;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class MaxUtf8BytesValidatorTest {
    private final MaxUtf8BytesValidator validator = new MaxUtf8BytesValidator();

    @MaxUtf8Bytes(72)
    private String annotated;

    MaxUtf8BytesValidatorTest() throws NoSuchFieldException {
        validator.initialize(MaxUtf8BytesValidatorTest.class.getDeclaredField("annotated")
                .getAnnotation(MaxUtf8Bytes.class));
    }

    @Test
    void shouldAcceptNullAndAsciiAtLimit() {
        assertThat(validator.isValid(null, null)).isTrue();
        assertThat(validator.isValid("a".repeat(72), null)).isTrue();
    }

    @Test
    void shouldRejectAsciiAboveLimit() {
        assertThat(validator.isValid("a".repeat(73), null)).isFalse();
    }

    @Test
    void shouldCountBytesNotCharacters() {
        assertThat(validator.isValid("ç".repeat(36), null)).isTrue();
        assertThat(validator.isValid("ç".repeat(37), null)).isFalse();
    }
}
