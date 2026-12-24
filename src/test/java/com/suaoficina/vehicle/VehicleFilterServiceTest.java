package com.suaoficina.vehicle;

import com.suaoficina.client.ClientRepository;
import com.suaoficina.exception.BusinessException;
import com.suaoficina.exception.InvalidSortException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class VehicleFilterServiceTest {

    @Mock
    private VehicleRepository vehicleRepository;

    @Mock
    private ClientRepository clientRepository;

    @InjectMocks
    private VehicleService vehicleService;

    private final Pageable pageable = PageRequest.of(0, 20);

    private void stubEmptySearch() {
        when(vehicleRepository.search(anyString(), anyString(), any(), any(), any(), any(), any(), any(), any(),
                any(Pageable.class))).thenReturn(new PageImpl<>(List.of()));
    }

    @Test
    @DisplayName("deve repassar todos os filtros ao repositório")
    void shouldPassEveryFilterToTheRepository() {
        stubEmptySearch();
        VehicleFilter filter = new VehicleFilter(" abc-1 ", true, 4L, " Honda ", " CG ", " 2020 ",
                LocalDate.of(2026, 3, 1), LocalDate.of(2026, 3, 31));

        vehicleService.findAll(filter, pageable);

        verify(vehicleRepository).search("abc-1", "abc1", true, 4L, "Honda", "CG", "2020",
                LocalDateTime.of(2026, 3, 1, 0, 0), LocalDateTime.of(2026, 4, 1, 0, 0), pageable);
    }

    @ParameterizedTest
    @ValueSource(strings = { "", "   " })
    @DisplayName("deve tratar marca, modelo e ano em branco como sem filtro")
    void shouldTreatBlankTextFiltersAsAbsent(String blank) {
        stubEmptySearch();

        vehicleService.findAll(new VehicleFilter(null, null, null, blank, blank, blank, null, null), pageable);

        verify(vehicleRepository).search("", "", null, null, null, null, null, null, null, pageable);
    }

    @Test
    @DisplayName("deve recusar a data inicial posterior à final")
    void shouldRejectInvertedPeriod() {
        VehicleFilter filter = new VehicleFilter(null, null, null, null, null, null, LocalDate.of(2026, 3, 2),
                LocalDate.of(2026, 3, 1));

        assertThatThrownBy(() -> vehicleService.findAll(filter, pageable))
                .isInstanceOf(BusinessException.class)
                .hasMessage("A data inicial de cadastro não pode ser posterior à data final");

        verifyNoInteractions(vehicleRepository);
    }

    @Test
    @DisplayName("deve ordenar pelos campos permitidos acrescentando o id como desempate")
    void shouldSortByAllowedFields() {
        stubEmptySearch();
        ArgumentCaptor<Pageable> captor = ArgumentCaptor.forClass(Pageable.class);

        vehicleService.findAll(new VehicleFilter(null, null, null, null, null, null, null, null),
                PageRequest.of(0, 20, Sort.by(Sort.Direction.DESC, "client.name")));

        verify(vehicleRepository).search(anyString(), anyString(), any(), any(), any(), any(), any(), any(), any(),
                captor.capture());
        assertThat(captor.getValue().getSort().stream().map(Sort.Order::getProperty))
                .containsExactly("client.name", "id");
    }

    @Test
    @DisplayName("deve recusar campo de ordenação fora da lista")
    void shouldRejectUnknownSortField() {
        assertThatThrownBy(() -> vehicleService.findAll(
                new VehicleFilter(null, null, null, null, null, null, null, null),
                PageRequest.of(0, 20, Sort.by("chassisNumber"))))
                .isInstanceOf(InvalidSortException.class);

        verifyNoInteractions(vehicleRepository);
    }
}
