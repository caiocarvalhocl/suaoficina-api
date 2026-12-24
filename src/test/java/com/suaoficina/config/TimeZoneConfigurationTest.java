package com.suaoficina.config;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.json.JsonTest;
import org.springframework.context.annotation.Import;

import java.time.Clock;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.TimeZone;

import static org.assertj.core.api.Assertions.assertThat;

@JsonTest
@Import(ClockConfig.class)
class TimeZoneConfigurationTest {

    @Autowired
    private Clock clock;

    @Autowired
    private ObjectMapper objectMapper;

    @Test
    void shouldUseBrasiliaTime() {
        ZoneId brasilia = ZoneId.of("America/Sao_Paulo");

        assertThat(TimeZone.getDefault().toZoneId()).isEqualTo(brasilia);
        assertThat(clock.getZone()).isEqualTo(brasilia);
    }

    @Test
    void shouldSerializeLocalDateTimeWithoutZone() throws Exception {
        LocalDateTime completedAt = LocalDateTime.of(2026, 3, 10, 23, 30);

        assertThat(objectMapper.writeValueAsString(completedAt)).isEqualTo("\"2026-03-10T23:30:00\"");
    }
}
