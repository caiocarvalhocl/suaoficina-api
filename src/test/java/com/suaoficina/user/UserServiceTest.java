package com.suaoficina.user;

import com.suaoficina.auth.AuthResponse;
import com.suaoficina.auth.AuthSession;
import com.suaoficina.auth.AuthService;
import com.suaoficina.exception.BusinessException;
import com.suaoficina.exception.ResourceNotFoundException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.crypto.password.PasswordEncoder;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;

import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class UserServiceTest {

    @Mock
    private UserRepository userRepository;

    @Mock
    private PasswordEncoder passwordEncoder;

    @Mock
    private AuthService authService;

    @Mock
    private com.suaoficina.mail.PasswordEmailService passwordEmails;

    @Mock
    private org.springframework.transaction.support.TransactionTemplate transactions;

    @Mock
    private com.suaoficina.auth.RefreshTokenRepository refreshTokens;

    @Mock
    private java.time.Clock clock;

    @Mock
    private com.suaoficina.audit.AuditLogger auditLogger;

    @InjectMocks
    private UserService userService;

    private User user;
    private UserRequest userRequest;

    @BeforeEach
    void setUp() {
        lenient().when(clock.instant()).thenReturn(java.time.Instant.parse("2026-01-01T12:00:00Z"));
        lenient().when(clock.getZone()).thenReturn(java.time.ZoneId.of("America/Sao_Paulo"));
        user = User.builder()
                .name("Admin")
                .email("admin@suaoficina.example")
                .passwordHash("hashedPassword")
                .role(Role.ADMIN)
                .active(true)
                .build();
        user.setId(1L);

        userRequest = UserRequest.builder()
                .name("Admin")
                .email("admin@suaoficina.example")
                .role(Role.ADMIN)
                .build();
    }

    private void mockTransaction() {
        when(transactions.execute(any())).thenAnswer(invocation ->
                ((org.springframework.transaction.support.TransactionCallback<?>) invocation.getArgument(0))
                        .doInTransaction(null));
    }

    private void mockCreationTransaction() {
        mockTransaction();
        when(clock.instant()).thenReturn(java.time.Instant.parse("2026-01-01T12:00:00Z"));
        when(clock.getZone()).thenReturn(java.time.ZoneId.of("America/Sao_Paulo"));
    }

    @Nested
    @DisplayName("create")
    class Create {

        @Test
        @DisplayName("deve criar usuário com sucesso")
        void shouldCreateUserSuccessfully() {
            when(userRepository.existsByEmail("admin@suaoficina.example")).thenReturn(false);
            when(passwordEncoder.encode(anyString())).thenReturn("hashedPassword");
            mockCreationTransaction();
            when(userRepository.save(any(User.class))).thenReturn(user);

            UserResponse result = userService.create(userRequest).user();

            assertThat(result.name()).isEqualTo("Admin");
            assertThat(result.email()).isEqualTo("admin@suaoficina.example");
            assertThat(result.role()).isEqualTo(Role.ADMIN);
            verify(userRepository).save(any(User.class));
        }

        @Test
        @DisplayName("deve lançar exceção quando email duplicado")
        void shouldThrowExceptionWhenEmailDuplicated() {
            when(userRepository.existsByEmail("admin@suaoficina.example")).thenReturn(true);
            mockTransaction();

            assertThatThrownBy(() -> userService.create(userRequest))
                    .isInstanceOf(BusinessException.class)
                    .hasMessageContaining("E-mail já cadastrado");

            verify(userRepository, never()).save(any());
        }

        @Test
        @DisplayName("deve usar role OPERADOR como padrão")
        void shouldUseOperadorAsDefaultRole() {
            userRequest = userRequest.toBuilder().role(null).build();
            when(userRepository.existsByEmail("admin@suaoficina.example")).thenReturn(false);
            when(passwordEncoder.encode(anyString())).thenReturn("hashedPassword");
            mockCreationTransaction();
            when(userRepository.save(any(User.class))).thenAnswer(i -> {
                User u = i.getArgument(0);
                u.setId(1L);
                return u;
            });

            UserResponse result = userService.create(userRequest).user();

            assertThat(result.role()).isEqualTo(Role.OPERADOR);
        }
    }

    @Nested
    @DisplayName("create with the mechanic role")
    class CreateMechanic {

        @Test
        @DisplayName("deve criar usuário com o nível de acesso mecânico")
        void shouldCreateMechanic() {
            userRequest = userRequest.toBuilder().role(Role.MECANICO).build();
            when(userRepository.existsByEmail("admin@suaoficina.example")).thenReturn(false);
            when(passwordEncoder.encode(anyString())).thenReturn("hashedPassword");
            mockCreationTransaction();
            when(userRepository.save(any(User.class))).thenAnswer(i -> i.getArgument(0));

            UserResponse result = userService.create(userRequest).user();

            assertThat(result.role()).isEqualTo(Role.MECANICO);
            assertThat(result.active()).isTrue();
        }
    }

    @Nested
    @DisplayName("findAll")
    class FindAll {

        private final Pageable pageable = PageRequest.of(0, 20);

        @Test
        @DisplayName("deve repassar o filtro de nível de acesso à consulta")
        void shouldPassRoleFilterToQuery() {
            user.setRole(Role.MECANICO);
            when(userRepository.search("", null, Role.MECANICO, null, null, pageable))
                    .thenReturn(new PageImpl<>(List.of(user)));

            Page<UserResponse> result = userService.findAll(new UserFilter(null, null, Role.MECANICO, null, null), pageable);

            assertThat(result.getContent()).extracting(UserResponse::role).containsExactly(Role.MECANICO);
        }
    }

    @Nested
    @DisplayName("findActiveMechanics")
    class FindActiveMechanics {

        @Test
        @DisplayName("deve devolver apenas id e nome dos mecânicos ativos")
        void shouldReturnIdAndNameOfActiveMechanics() {
            user.setRole(Role.MECANICO);
            when(userRepository.findByRoleAndActiveTrueOrderByNameAsc(Role.MECANICO)).thenReturn(List.of(user));

            List<MechanicResponse> result = userService.findActiveMechanics();

            assertThat(result).containsExactly(new MechanicResponse(1L, "Admin"));
        }
    }

    @Nested
    @DisplayName("changeMyPassword")
    class ChangeMyPassword {

        @Test
        @DisplayName("deve alterar senha, invalidar os tokens antigos e devolver a nova sessão")
        void shouldChangePasswordSuccessfully() {
            AuthSession session = new AuthSession(AuthResponse.builder().token("novo").build(), "novo-refresh", null);
            when(userRepository.lockById(1L)).thenReturn(Optional.of(user));
            when(passwordEncoder.matches("senhaAtual", "hashedPassword")).thenReturn(true);
            when(passwordEncoder.encode("novaSenha")).thenReturn("newHashedPassword");
            when(userRepository.save(user)).thenReturn(user);
            when(authService.startSession(user)).thenReturn(session);

            AuthSession result = userService.changeMyPassword(1L, "senhaAtual", "novaSenha");

            assertThat(result).isSameAs(session);
            assertThat(user.getPasswordHash()).isEqualTo("newHashedPassword");
            assertThat(user.getTokenVersion()).isEqualTo(1);
        }

        @Test
        @DisplayName("deve lançar exceção quando senha atual incorreta")
        void shouldThrowExceptionWhenCurrentPasswordIncorrect() {
            when(userRepository.lockById(1L)).thenReturn(Optional.of(user));
            when(passwordEncoder.matches("senhaErrada", "hashedPassword")).thenReturn(false);

            assertThatThrownBy(() -> userService.changeMyPassword(1L, "senhaErrada", "novaSenha"))
                    .isInstanceOf(BusinessException.class)
                    .hasMessageContaining("Senha atual incorreta");

            assertThat(user.getTokenVersion()).isZero();
            verify(userRepository, never()).save(any());
            verifyNoInteractions(authService);
        }
    }

    @Nested
    @DisplayName("changePassword")
    class ChangePassword {

        @Test
        @DisplayName("deve trocar a senha e invalidar os tokens do usuário")
        void shouldChangePasswordAndRevokeTokens() {
            when(userRepository.lockById(1L)).thenReturn(Optional.of(user));
            when(passwordEncoder.encode("novaSenha")).thenReturn("newHashedPassword");

            userService.changePassword(1L, "novaSenha");

            assertThat(user.getPasswordHash()).isEqualTo("newHashedPassword");
            assertThat(user.getTokenVersion()).isEqualTo(1);
            verify(userRepository).save(user);
        }

        @Test
        @DisplayName("deve lançar exceção quando o usuário não existe")
        void shouldThrowWhenUserNotFound() {
            when(userRepository.lockById(99L)).thenReturn(Optional.empty());

            assertThatThrownBy(() -> userService.changePassword(99L, "novaSenha"))
                    .isInstanceOf(ResourceNotFoundException.class);
        }
    }

    @Nested
    @DisplayName("toggleStatus")
    class ToggleStatus {

        @Test
        @DisplayName("deve desativar usuário ativo")
        void shouldDeactivateActiveUser() {
            user.setActive(true);
            when(userRepository.lockById(1L)).thenReturn(Optional.of(user));
            when(userRepository.save(any(User.class))).thenAnswer(i -> i.getArgument(0));

            UserResponse result = userService.toggleStatus(1L, 2L);

            assertThat(result.active()).isFalse();
        }

        @Test
        @DisplayName("deve ativar usuário inativo")
        void shouldActivateInactiveUser() {
            user.setActive(false);
            when(userRepository.lockById(1L)).thenReturn(Optional.of(user));
            when(userRepository.save(any(User.class))).thenAnswer(i -> i.getArgument(0));

            UserResponse result = userService.toggleStatus(1L, 2L);

            assertThat(result.active()).isTrue();
        }

        @Test
        @DisplayName("deve impedir que o usuário altere o próprio status")
        void shouldNotToggleOwnStatus() {
            assertThatThrownBy(() -> userService.toggleStatus(1L, 1L))
                    .isInstanceOf(BusinessException.class)
                    .hasMessageContaining("própria conta");

            verify(userRepository, never()).save(any());
        }
    }

    @Nested
    @DisplayName("updateMyProfile")
    class UpdateMyProfile {

        @Test
        @DisplayName("deve ignorar o nível de acesso enviado por um mecânico")
        void shouldIgnoreRoleSentByMechanic() {
            user.setRole(Role.MECANICO);
            var request = new UpdateMyProfileRequest("Novo Nome", user.getEmail(), null);
            when(userRepository.lockById(1L)).thenReturn(Optional.of(user));
            when(userRepository.save(any(User.class))).thenAnswer(i -> i.getArgument(0));

            UserResponse result = userService.updateMyProfile(1L, request);

            assertThat(result.name()).isEqualTo("Novo Nome");
            assertThat(result.role()).isEqualTo(Role.MECANICO);
        }

        @Test
        void shouldRequirePasswordForEmailChange() {
            var request = new UpdateMyProfileRequest(user.getName(), "new@test.com", null);
            when(userRepository.lockById(user.getId())).thenReturn(Optional.of(user));

            assertThatThrownBy(() -> userService.updateMyProfile(user.getId(), request))
                    .isInstanceOf(BusinessException.class)
                    .hasMessage("Informe a senha atual para alterar o e-mail");
            verify(userRepository, never()).save(any());
        }
    }

    @Nested
    @DisplayName("update")
    class Update {

        @Test
        @DisplayName("deve permitir que um admin promova um operador")
        void shouldPromoteOperatorToAdmin() {
            user.setId(2L);
            user.setRole(Role.OPERADOR);
            UserUpdateRequest request = UserUpdateRequest
                    .builder()
                    .name(user.getName())
                    .email(user.getEmail())
                    .role(Role.ADMIN)
                    .build();

            when(userRepository.lockById(2L)).thenReturn(Optional.of(user));
            when(userRepository.save(any(User.class))).thenAnswer(i -> i.getArgument(0));

            UserResponse result = userService.update(2L, request, 1L);

            assertThat(result.role()).isEqualTo(Role.ADMIN);
        }

        @Test
        @DisplayName("deve permitir que um admin torne um operador mecânico")
        void shouldTurnOperatorIntoMechanic() {
            user.setId(2L);
            user.setRole(Role.OPERADOR);
            UserUpdateRequest request = UserUpdateRequest
                    .builder()
                    .name(user.getName())
                    .email(user.getEmail())
                    .role(Role.MECANICO)
                    .build();
            when(userRepository.lockById(2L)).thenReturn(Optional.of(user));
            when(userRepository.save(any(User.class))).thenAnswer(i -> i.getArgument(0));

            UserResponse result = userService.update(2L, request, 1L);

            assertThat(result.role()).isEqualTo(Role.MECANICO);
        }

        @Test
        @DisplayName("deve bloquear um admin de se tornar mecânico")
        void shouldBlockAdminFromBecomingMechanic() {
            UserUpdateRequest request = UserUpdateRequest
                    .builder()
                    .name(user.getName())
                    .email(user.getEmail())
                    .role(Role.MECANICO)
                    .build();
            when(userRepository.lockById(1L)).thenReturn(Optional.of(user));

            assertThatThrownBy(() -> userService.update(1L, request, 1L))
                    .isInstanceOf(BusinessException.class)
                    .hasMessageContaining("Não é possível alterar seu próprio nível de acesso");
            assertThat(user.getRole()).isEqualTo(Role.ADMIN);
            verify(userRepository, never()).save(any());
        }

        @Test
        @DisplayName("deve permitir que um admin altere o próprio nome mantendo o nível de acesso")
        void shouldUpdateOwnNameKeepingRole() {
            UserUpdateRequest request = UserUpdateRequest
                    .builder()
                    .name("Novo Nome")
                    .email(user.getEmail())
                    .role(Role.ADMIN)
                    .build();

            when(userRepository.lockById(1L)).thenReturn(Optional.of(user));
            when(userRepository.save(any(User.class))).thenAnswer(i -> i.getArgument(0));

            UserResponse result = userService.update(1L, request, 1L);

            assertThat(result.name()).isEqualTo("Novo Nome");
            assertThat(result.role()).isEqualTo(Role.ADMIN);
        }

        @Test
        @DisplayName("deve bloquear um admin trocar seu próprio nível de acesso (update)")
        void shouldBlockChangeOwnRoleOnUpdate() {
            UserUpdateRequest request = UserUpdateRequest
                    .builder()
                    .name(user.getName())
                    .email(user.getEmail())
                    .role(Role.OPERADOR)
                    .build();

            when(userRepository.lockById(user.getId())).thenReturn(Optional.of(user));

            assertThatThrownBy(() -> userService.update(user.getId(), request, user.getId()))
                    .isInstanceOf(BusinessException.class)
                    .hasMessageContaining("Não é possível alterar seu próprio nível de acesso");
            assertThat(user.getRole()).isEqualTo(Role.ADMIN);
            verify(userRepository, never()).save(any());
        }

        @Test
        @DisplayName("deve bloquear a troca do próprio nível de acesso com id acima de 127")
        void shouldBlockChangeOwnRoleWithLargeId() {
            user.setId(200L);
            UserUpdateRequest request = UserUpdateRequest
                    .builder()
                    .name(user.getName())
                    .email(user.getEmail())
                    .role(Role.OPERADOR)
                    .build();

            when(userRepository.lockById(200L)).thenReturn(Optional.of(user));

            assertThatThrownBy(() -> userService.update(200L, request, 200L))
                    .isInstanceOf(BusinessException.class)
                    .hasMessageContaining("Não é possível alterar seu próprio nível de acesso");
            verify(userRepository, never()).save(any());
        }
    }
}
