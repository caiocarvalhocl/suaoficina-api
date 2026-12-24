package com.suaoficina.auth;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import static org.assertj.core.api.Assertions.*;

class TotpTest {
    private static final String SECRET = "GEZDGNBVGY3TQOJQGEZDGNBVGY3TQOJQ";

    @ParameterizedTest
    @CsvSource({"59,287082", "1111111109,081804", "1111111111,050471", "1234567890,005924",
            "2000000000,279037", "20000000000,353130"})
    void matchesRfc6238Vectors(long seconds, String expected) {
        Totp totp = new Totp(Clock.fixed(Instant.ofEpochSecond(seconds), ZoneOffset.UTC));
        assertThat(totp.generateCode(SECRET, seconds / 30)).isEqualTo(expected);
    }

    @Test
    void validatesToleranceAndRejectsReplay() {
        var totp = new Totp(Clock.fixed(Instant.ofEpochSecond(90), ZoneOffset.UTC));
        assertThat(totp.acceptedStep(SECRET, totp.generateCode(SECRET, 2), null)).isEqualTo(2L);
        assertThat(totp.acceptedStep(SECRET, totp.generateCode(SECRET, 4), 3L)).isEqualTo(4L);
        assertThat(totp.acceptedStep(SECRET, totp.generateCode(SECRET, 3), 3L)).isNull();
        assertThat(totp.acceptedStep(SECRET, totp.generateCode(SECRET, 5), null)).isNull();
    }

    @Test
    void encryptsWithFreshIvAndAuthenticatesCiphertext() {
        var encryption = new TotpEncryption("MDEyMzQ1Njc4OWFiY2RlZjAxMjM0NTY3ODlhYmNkZWY=", "");
        String first = encryption.encrypt(SECRET);
        String second = encryption.encrypt(SECRET);
        assertThat(first).isNotEqualTo(second).doesNotContain(SECRET);
        assertThat(encryption.decrypt(first)).isEqualTo(SECRET);
        assertThat(encryption.decrypt(second)).isEqualTo(SECRET);
        assertThatThrownBy(() -> encryption.decrypt("invalid")).isInstanceOf(IllegalStateException.class);
    }
}
