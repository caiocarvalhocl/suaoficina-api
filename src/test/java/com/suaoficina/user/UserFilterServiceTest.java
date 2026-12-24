package com.suaoficina.user;

import com.suaoficina.auth.AuthService;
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
import org.springframework.security.crypto.password.PasswordEncoder;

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
class UserFilterServiceTest {

    @Mock
    private UserRepository userRepository;

    @Mock
    private PasswordEncoder passwordEncoder;

    @Mock
    private AuthService authService;

    @Mock
    private com.suaoficina.audit.AuditLogger auditLogger;

    @InjectMocks
    private UserService userService;

    private final Pageable pageable = PageRequest.of(0, 20);

    private void stubEmptySearch() {
        when(userRepository.search(anyString(), any(), any(), any(), any(), any(Pageable.class)))
                .thenReturn(new PageImpl<>(List.of()));
    }

    @Test
    @DisplayName("deve repassar o nível de acesso e o período de cadastro incluindo o último dia")
    void shouldPassRoleAndRegistrationPeriod() {
        stubEmptySearch();

        userService.findAll(new UserFilter("ana", true, Role.OPERADOR, LocalDate.of(2026, 3, 1),
                LocalDate.of(2026, 3, 31)), pageable);

        verify(userRepository).search("ana", true, Role.OPERADOR, LocalDateTime.of(2026, 3, 1, 0, 0),
                LocalDateTime.of(2026, 4, 1, 0, 0), pageable);
    }

    @Test
    @DisplayName("deve deixar os filtros opcionais nulos quando não são informados")
    void shouldLeaveOptionalFiltersNull() {
        stubEmptySearch();

        userService.findAll(new UserFilter(null, null, null, null, null), pageable);

        verify(userRepository).search("", null, null, null, null, pageable);
    }

    @Test
    @DisplayName("deve recusar a data inicial posterior à final")
    void shouldRejectInvertedPeriod() {
        assertThatThrownBy(() -> userService.findAll(
                new UserFilter(null, null, null, LocalDate.of(2026, 3, 2), LocalDate.of(2026, 3, 1)), pageable))
                .isInstanceOf(BusinessException.class)
                .hasMessage("A data inicial de cadastro não pode ser posterior à data final");

        verifyNoInteractions(userRepository);
    }

    @Test
    @DisplayName("deve ordenar pelos campos permitidos acrescentando o id como desempate")
    void shouldSortByAllowedFields() {
        stubEmptySearch();
        ArgumentCaptor<Pageable> captor = ArgumentCaptor.forClass(Pageable.class);

        userService.findAll(new UserFilter(null, null, null, null, null),
                PageRequest.of(0, 20, Sort.by(Sort.Direction.DESC, "role")));

        verify(userRepository).search(anyString(), any(), any(), any(), any(), captor.capture());
        assertThat(captor.getValue().getSort().stream().map(Sort.Order::getProperty))
                .containsExactly("role", "id");
    }

    @Test
    @DisplayName("deve recusar a ordenação pelo hash da senha")
    void shouldRejectSortByPasswordHash() {
        assertThatThrownBy(() -> userService.findAll(new UserFilter(null, null, null, null, null),
                PageRequest.of(0, 20, Sort.by("passwordHash"))))
                .isInstanceOf(InvalidSortException.class);

        verifyNoInteractions(userRepository);
    }
}
