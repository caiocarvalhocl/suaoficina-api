package com.suaoficina.vehicle;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;

import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class VehicleRevisionServiceTest {

    private static final LocalDate TODAY = LocalDate.of(2026, 6, 15);

    @Mock
    private VehicleRepository vehicleRepository;

    private VehicleRevisionService service;

    @BeforeEach
    void setUp() {
        Clock clock = Clock.fixed(TODAY.atTime(10, 0).toInstant(ZoneOffset.UTC), ZoneOffset.UTC);
        service = new VehicleRevisionService(vehicleRepository, clock);
    }

    @Test
    @DisplayName("deve consultar com a data de hoje do relógio e ignorar a ordenação pedida")
    void shouldQueryWithClockDateAndIgnoreSort() {
        Pageable sorted = PageRequest.of(2, 10, Sort.by("licensePlate").descending());
        when(vehicleRepository.findDueForRevision(eq(TODAY), any(Pageable.class))).thenReturn(Page.empty());

        service.findDueForRevision(sorted, true);

        ArgumentCaptor<Pageable> pageable = ArgumentCaptor.forClass(Pageable.class);
        verify(vehicleRepository).findDueForRevision(eq(TODAY), pageable.capture());
        assertThat(pageable.getValue().getPageNumber()).isEqualTo(2);
        assertThat(pageable.getValue().getPageSize()).isEqualTo(10);
        assertThat(pageable.getValue().getSort().isUnsorted()).isTrue();
    }

    @Test
    @DisplayName("deve calcular meses e quilômetros desde o último atendimento")
    void shouldComputeMonthsAndKilometers() {
        VehicleRevisionRow row = row(6, 5000, 18000, LocalDateTime.of(2025, 11, 10, 9, 0), 10000);
        stubPage(row);

        VehicleRevisionResponse result = firstResult();

        assertThat(result.lastServiceDate()).isEqualTo(LocalDate.of(2025, 11, 10));
        assertThat(result.monthsSinceLastService()).isEqualTo(7);
        assertThat(result.kmSinceLastService()).isEqualTo(8000);
        assertThat(result.triggeredBy()).containsExactly(RevisionCriterion.MONTHS, RevisionCriterion.KM);
    }

    @Test
    @DisplayName("deve contar o mês só quando o dia do mês foi alcançado")
    void shouldCountMonthOnlyWhenDayOfMonthIsReached() {
        stubPage(row(6, null, null, LocalDateTime.of(2025, 12, 16, 9, 0), null));

        VehicleRevisionResponse result = firstResult();

        assertThat(result.monthsSinceLastService()).isEqualTo(5);
        assertThat(result.triggeredBy()).isEmpty();
    }

    @Test
    @DisplayName("deve apontar só os meses quando o critério de quilômetros não se aplica")
    void shouldTriggerOnlyMonthsWhenKmDoesNotApply() {
        stubPage(row(6, 5000, 90000, LocalDateTime.of(2025, 12, 15, 9, 0), null));

        VehicleRevisionResponse result = firstResult();

        assertThat(result.kmSinceLastService()).isNull();
        assertThat(result.triggeredBy()).containsExactly(RevisionCriterion.MONTHS);
    }

    @Test
    @DisplayName("deve apontar só os quilômetros quando o intervalo em meses não foi configurado")
    void shouldTriggerOnlyKmWhenMonthsIntervalIsMissing() {
        stubPage(row(null, 5000, 15000, LocalDateTime.of(2026, 6, 1, 9, 0), 10000));

        VehicleRevisionResponse result = firstResult();

        assertThat(result.triggeredBy()).containsExactly(RevisionCriterion.KM);
    }

    private VehicleRevisionResponse firstResult() {
        return service.findDueForRevision(PageRequest.of(0, 20), true).getContent().get(0);
    }

    private void stubPage(VehicleRevisionRow row) {
        when(vehicleRepository.findDueForRevision(eq(TODAY), any(Pageable.class)))
                .thenReturn(new PageImpl<>(List.of(row)));
    }

    private VehicleRevisionRow row(Integer intervalMonths, Integer intervalKm, Integer currentMileage,
            LocalDateTime lastServiceAt, Integer lastServiceMileage) {
        return new VehicleRevisionRow(1L, "Cliente", "(11) 99999-0000", 2L, "ABC1D23", "Honda", "CG 160",
                currentMileage, intervalMonths, intervalKm, 3L, lastServiceAt, lastServiceMileage);
    }
}
