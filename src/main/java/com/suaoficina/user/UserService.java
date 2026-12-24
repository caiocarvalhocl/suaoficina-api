package com.suaoficina.user;

import com.suaoficina.audit.AuditLogger;
import com.suaoficina.auth.AuthSession;
import com.suaoficina.auth.AuthService;
import com.suaoficina.auth.RefreshTokenRepository;
import com.suaoficina.exception.BusinessException;
import com.suaoficina.exception.ResourceNotFoundException;
import com.suaoficina.exception.InvalidTokenException;
import com.suaoficina.mail.PasswordEmailService;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.transaction.support.TransactionTemplate;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.LocalDateTime;
import com.suaoficina.shared.DatePeriod;
import com.suaoficina.shared.SortableFields;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.math.BigDecimal;

@Service
@RequiredArgsConstructor
public class UserService {
    private static final SortableFields SORTABLE_FIELDS = SortableFields.of("id", "name", "email", "role", "active",
            "createdAt");

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final AuthService authService;
    private final RefreshTokenRepository refreshTokens;
    private final PasswordEmailService passwordEmails;
    private final Clock clock;
    private final TransactionTemplate transactions;
    private final AuditLogger auditLogger;
    private final SecureRandom random = new SecureRandom();

    @Value("${app.security.temporary-password-hours}")
    private long temporaryPasswordHours;

    @Transactional
    public UserResponse updateMyProfile(Long id, UpdateMyProfileRequest request) {
        User user = userRepository.lockById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Usuário não encontrado"));

        if (!user.getEmail().equals(request.email())) {
            if (request.currentPassword() == null || request.currentPassword().isBlank()) {
                throw new BusinessException("Informe a senha atual para alterar o e-mail");
            }
            if (!passwordEncoder.matches(request.currentPassword(), user.getPasswordHash())) {
                throw new BusinessException("Senha atual incorreta");
            }
            if (userRepository.existsByEmail(request.email())) {
                throw new BusinessException("E-mail já cadastrado para outro usuário");
            }
            revokeSessions(user);
            auditLogger.event("USER_EMAIL_CHANGED", id, "userId", id);
        }

        user.setName(request.name());
        user.setEmail(request.email());

        return UserResponse.fromEntity(userRepository.save(user), user.getRole() == Role.ADMIN);
    }

    @Transactional
    public AuthSession changeMyPassword(Long id, String currentPassword, String newPassword) {
        User user = userRepository.lockById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Usuário não encontrado"));

        if (user.isMustChangePassword() && user.temporaryPasswordExpired(LocalDateTime.now(clock))) {
            throw new InvalidTokenException("Senha temporária expirada. Peça ao administrador um novo envio.");
        }
        if (!passwordEncoder.matches(currentPassword, user.getPasswordHash())) {
            throw new BusinessException("Senha atual incorreta");
        }

        if (passwordEncoder.matches(newPassword, user.getPasswordHash())) {
            throw new BusinessException("A nova senha deve ser diferente da atual");
        }
        if (newPassword.equalsIgnoreCase(user.getEmail())) {
            throw new BusinessException("A nova senha deve ser diferente do e-mail.");
        }
        user.clearTemporaryPassword();
        user.setPasswordHash(passwordEncoder.encode(newPassword));
        revokeSessions(user);
        AuthSession response = authService.startSession(userRepository.save(user));
        auditLogger.event("PASSWORD_CHANGED", id, "userId", id, "origem", AuditLogger.PasswordOrigin.SELF);
        return response;
    }

    @Transactional(readOnly = true)
    public Page<UserResponse> findAll(UserFilter filter, Pageable pageable) {
        Pageable sortedPageable = SORTABLE_FIELDS.apply(pageable);
        DatePeriod created = DatePeriod.of(filter.createdFrom(), filter.createdTo(), "cadastro");
        String term = filter.search() == null || filter.search().isBlank() ? "" : filter.search();
        Page<User> users = userRepository.search(term, filter.active(), filter.role(), created.start(),
                created.endExclusive(), sortedPageable);

        return users.map(UserResponse::fromEntity);
    }

    @Transactional(readOnly = true)
    public List<MechanicResponse> findActiveMechanics() {
        return userRepository.findByRoleAndActiveTrueOrderByNameAsc(Role.MECANICO).stream()
                .map(MechanicResponse::fromEntity)
                .toList();
    }

    @Transactional(readOnly = true)
    public UserResponse findById(Long id) {
        return UserResponse.fromEntity(userRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Usuário não encontrado")));
    }

    public UserCreationResponse create(UserRequest request) {
        String password = generateTemporaryPassword();
        User user = transactions.execute(status -> createUser(request, password));
        Long actor = auditLogger.actor();
        auditLogger.event("USER_CREATED", actor, "userId", user.getId(), "role", user.getRole());
        if (user.isCanReversePayments()) {
            auditLogger.event("USER_REVERSAL_PERMISSION_CHANGED", actor, "userId", user.getId(), "canReversePayments", true);
        }
        auditLogger.event("TEMPORARY_PASSWORD_ISSUED", actor, "targetUserId", user.getId());
        return new UserCreationResponse(UserResponse.fromEntity(user),
                passwordEmails.temporaryPassword(user, password, temporaryPasswordHours));
    }

    private User createUser(UserRequest request, String password) {
        if (userRepository.existsByEmail(request.email())) {
            throw new BusinessException("E-mail já cadastrado");
        }
        User user = User.builder()
                .name(request.name())
                .email(request.email())
                .role(request.role() != null ? request.role() : Role.OPERADOR)
                .active(true).build();
        user.setCanReversePayments(user.getRole() == Role.OPERADOR && Boolean.TRUE.equals(request.canReversePayments()));
        setCommission(user, request.commissionPercent());
        applyTemporaryPassword(user, password);
        return userRepository.save(user);
    }

    public EmailSentResponse resendTemporaryPassword(Long id, Long currentUserId) {
        if (isTheUserLogged(id, currentUserId)) {
            throw new BusinessException("Use a troca de senha do seu perfil.");
        }
        String password = generateTemporaryPassword();
        User user = transactions.execute(status -> {
            User target = userRepository.lockById(id)
                    .orElseThrow(() -> new ResourceNotFoundException("Usuário não encontrado"));
            if (!target.isEnabled()) {
                throw new BusinessException("Usuário inativo");
            }
            applyTemporaryPassword(target, password);
            revokeSessions(target);
            return userRepository.save(target);
        });
        auditLogger.event("TEMPORARY_PASSWORD_ISSUED", currentUserId, "targetUserId", user.getId());
        auditLogger.event("PASSWORD_CHANGED", currentUserId, "userId", user.getId(), "origem", AuditLogger.PasswordOrigin.ADMIN);
        return new EmailSentResponse(passwordEmails.temporaryPassword(user, password, temporaryPasswordHours));
    }

    private void applyTemporaryPassword(User user, String password) {
        user.setPasswordHash(passwordEncoder.encode(password));
        user.setMustChangePassword(true);
        user.setPasswordExpiresAt(LocalDateTime.now(clock).plusHours(temporaryPasswordHours));
    }

    private String generateTemporaryPassword() {
        String alphabet = "ABCDEFGHJKLMNPQRSTUVWXYZabcdefghjkmnpqrstuvwxyz23456789";
        StringBuilder password = new StringBuilder();
        for (int i = 0; i < 12; i++) {
            password.append(alphabet.charAt(random.nextInt(alphabet.length())));
        }
        return password.toString();
    }

    @Transactional
    public UserResponse update(Long id, UserUpdateRequest request, Long currentUserId) {
        User user = userRepository.lockById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Usuário não encontrado"));
        if (!user.getEmail().equals(request.email()) && userRepository.existsByEmail(request.email())) {
            throw new BusinessException("E-mail já cadastrado para outro usuário");
        }
        if (!user.getEmail().equals(request.email())) {
            revokeSessions(user);
            auditLogger.event("USER_EMAIL_CHANGED", currentUserId, "userId", id);
        }
        user.setName(request.name());
        user.setEmail(request.email());

        if (request.role() != null && user.getRole() != request.role()) {
            if (!isTheUserLogged(id, currentUserId)) {
                user.setRole(request.role());
                auditLogger.event("USER_ROLE_CHANGED", currentUserId, "userId", id, "role", user.getRole());
            } else {
                throw new BusinessException("Não é possível alterar seu próprio nível de acesso");
            }
        }

        setCommission(user, request.commissionPercent());
        boolean permission = user.getRole() == Role.OPERADOR
                && (request.canReversePayments() == null ? user.isCanReversePayments() : request.canReversePayments());
        if (permission != user.isCanReversePayments()) {
            user.setCanReversePayments(permission);
            auditLogger.event("USER_REVERSAL_PERMISSION_CHANGED", currentUserId, "userId", id, "canReversePayments", permission);
        }
        return UserResponse.fromEntity(userRepository.save(user));
    }

    @Transactional
    public UserResponse toggleStatus(Long id, Long currentUserId) {
        ensureNotSelf(id, currentUserId);
        User user = userRepository.lockById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Usuário não encontrado"));
        user.setActive(!user.getActive());
        revokeSessions(user);
        auditLogger.event("USER_STATUS_CHANGED", currentUserId, "userId", id, "active", user.getActive());
        return UserResponse.fromEntity(userRepository.save(user));
    }

    @Transactional
    public void changePassword(Long id, String newPassword) {
        User user = userRepository.lockById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Usuário não encontrado"));
        if (passwordEncoder.matches(newPassword, user.getPasswordHash())) {
            throw new BusinessException("A nova senha deve ser diferente da atual");
        }
        if (newPassword.equalsIgnoreCase(user.getEmail())) {
            throw new BusinessException("A nova senha deve ser diferente do e-mail.");
        }
        user.clearTemporaryPassword();
        user.setPasswordHash(passwordEncoder.encode(newPassword));
        revokeSessions(user);
        userRepository.save(user);
        auditLogger.event("PASSWORD_CHANGED", auditLogger.actor(), "userId", id, "origem", AuditLogger.PasswordOrigin.ADMIN);
    }

    private void setCommission(User user, BigDecimal percent) {
        if (percent != null && user.getRole() != Role.MECANICO) {
            throw new BusinessException("Comissão é permitida apenas para mecânicos");
        }
        user.setCommissionPercent(percent);
    }

    private void revokeSessions(User user) {
        user.revokeTokens();
        refreshTokens.revokeAll(user.getId(), LocalDateTime.now(clock));
    }

    private void ensureNotSelf(Long id, Long currentUserId) {
        if (isTheUserLogged(id, currentUserId)) {
            throw new BusinessException("Você não pode ativar ou desativar a própria conta");
        }
    }

    private boolean isTheUserLogged(Long id, Long currentUserId) {
        return id.equals(currentUserId);
    }
}
