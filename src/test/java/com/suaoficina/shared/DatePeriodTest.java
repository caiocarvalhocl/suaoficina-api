package com.suaoficina.shared;

import com.suaoficina.exception.BusinessException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.time.LocalDateTime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class DatePeriodTest {

    @Test
    @DisplayName("deve ir do início do dia inicial até o início do dia seguinte ao final")
    void shouldCoverWholeDaysInclusively() {
        DatePeriod period = DatePeriod.of(LocalDate.of(2026, 3, 1), LocalDate.of(2026, 3, 31), "cadastro");

        assertThat(period.start()).isEqualTo(LocalDateTime.of(2026, 3, 1, 0, 0));
        assertThat(period.endExclusive()).isEqualTo(LocalDateTime.of(2026, 4, 1, 0, 0));
    }

    @Test
    @DisplayName("deve aceitar um único dia")
    void shouldAcceptSingleDay() {
        DatePeriod period = DatePeriod.of(LocalDate.of(2026, 3, 10), LocalDate.of(2026, 3, 10), "cadastro");

        assertThat(period.start()).isEqualTo(LocalDateTime.of(2026, 3, 10, 0, 0));
        assertThat(period.endExclusive()).isEqualTo(LocalDateTime.of(2026, 3, 11, 0, 0));
    }

    @Test
    @DisplayName("deve aceitar só a data inicial ou só a final")
    void shouldAcceptOpenEnds() {
        DatePeriod onlyFrom = DatePeriod.of(LocalDate.of(2026, 3, 10), null, "cadastro");
        DatePeriod onlyTo = DatePeriod.of(null, LocalDate.of(2026, 12, 31), "cadastro");

        assertThat(onlyFrom.start()).isEqualTo(LocalDateTime.of(2026, 3, 10, 0, 0));
        assertThat(onlyFrom.endExclusive()).isNull();
        assertThat(onlyTo.start()).isNull();
        assertThat(onlyTo.endExclusive()).isEqualTo(LocalDateTime.of(2027, 1, 1, 0, 0));
    }

    @Test
    @DisplayName("deve deixar o período em aberto sem datas")
    void shouldLeavePeriodOpenWithoutDates() {
        DatePeriod period = DatePeriod.of(null, null, "cadastro");

        assertThat(period.start()).isNull();
        assertThat(period.endExclusive()).isNull();
    }

    @Test
    @DisplayName("deve recusar a data inicial posterior à final")
    void shouldRejectFromAfterTo() {
        assertThatThrownBy(() -> DatePeriod.of(LocalDate.of(2026, 3, 11), LocalDate.of(2026, 3, 10), "abertura"))
                .isInstanceOf(BusinessException.class)
                .hasMessage("A data inicial de abertura não pode ser posterior à data final");
    }
}
