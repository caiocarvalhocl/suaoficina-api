package com.suaoficina.client;

import com.suaoficina.exception.BusinessException;
import com.suaoficina.exception.InvalidSortException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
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
class ClientFilterServiceTest {

    @Mock
    private ClientRepository clientRepository;

    @InjectMocks
    private ClientService clientService;

    private final Pageable pageable = PageRequest.of(0, 20);

    private void stubEmptySearch() {
        when(clientRepository.search(anyString(), any(), any(), any(), any(Pageable.class)))
                .thenReturn(new PageImpl<>(List.of()));
    }

    @Test
    @DisplayName("deve repassar o período de cadastro incluindo o último dia")
    void shouldPassRegistrationPeriodIncludingLastDay() {
        stubEmptySearch();

        clientService.findAll(new ClientFilter(" Ana ", true, LocalDate.of(2026, 3, 1), LocalDate.of(2026, 3, 31)),
                pageable);

        verify(clientRepository).search("Ana", true, LocalDateTime.of(2026, 3, 1, 0, 0),
                LocalDateTime.of(2026, 4, 1, 0, 0), pageable);
    }

    @Test
    @DisplayName("deve deixar o período nulo quando não é informado")
    void shouldLeavePeriodNullWhenMissing() {
        stubEmptySearch();

        clientService.findAll(new ClientFilter(null, null, null, null), pageable);

        verify(clientRepository).search("", null, null, null, pageable);
    }

    @Test
    @DisplayName("deve recusar a data inicial posterior à final")
    void shouldRejectInvertedPeriod() {
        assertThatThrownBy(() -> clientService.findAll(
                new ClientFilter(null, null, LocalDate.of(2026, 3, 2), LocalDate.of(2026, 3, 1)), pageable))
                .isInstanceOf(BusinessException.class)
                .hasMessage("A data inicial de cadastro não pode ser posterior à data final");

        verifyNoInteractions(clientRepository);
    }

    @Test
    @DisplayName("deve ordenar pelos campos permitidos acrescentando o id como desempate")
    void shouldSortByAllowedFields() {
        stubEmptySearch();
        ArgumentCaptor<Pageable> captor = ArgumentCaptor.forClass(Pageable.class);

        clientService.findAll(new ClientFilter(null, null, null, null),
                PageRequest.of(0, 20, Sort.by(Sort.Direction.DESC, "city")));

        verify(clientRepository).search(anyString(), any(), any(), any(), captor.capture());
        assertThat(captor.getValue().getSort().stream().map(Sort.Order::getProperty))
                .containsExactly("city", "id");
    }

    @Test
    @DisplayName("deve recusar campo de ordenação fora da lista")
    void shouldRejectUnknownSortField() {
        assertThatThrownBy(() -> clientService.findAll(new ClientFilter(null, null, null, null),
                PageRequest.of(0, 20, Sort.by("vehicles"))))
                .isInstanceOf(InvalidSortException.class);

        verifyNoInteractions(clientRepository);
    }
}
