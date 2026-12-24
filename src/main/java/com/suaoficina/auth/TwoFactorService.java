package com.suaoficina.auth;

import com.suaoficina.audit.AuditLogger;
import com.suaoficina.exception.BusinessException;
import com.suaoficina.exception.ConflictException;
import com.suaoficina.exception.ResourceNotFoundException;
import com.suaoficina.exception.ForbiddenOperationException;
import com.suaoficina.user.User;
import com.suaoficina.user.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.LocalDateTime;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;

@Service
@RequiredArgsConstructor
public class TwoFactorService {
    private static final String ALPHABET = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789";
    private final UserRepository users;
    private final TotpRecoveryCodeRepository recoveryCodes;
    private final RefreshTokenRepository refreshTokens;
    private final Totp totp;
    private final TotpEncryption encryption;
    private final PasswordEncoder passwordEncoder;
    private final AuditLogger audit;
    private final Clock clock;
    private final SecureRandom random = new SecureRandom();

    @Transactional
    public SetupResponse setup(Long id) {
        User user = lockAdmin(id);
        ensureDisabled(user);
        String secret = totp.generateSecret();
        user.setTotpSecretEncrypted(encryption.encrypt(secret));
        user.setTotpLastStep(null);
        audit.event("TWO_FACTOR_SETUP_STARTED", id, "userId", id);
        String email = URLEncoder.encode(user.getEmail(), StandardCharsets.UTF_8).replace("+", "%20");
        return new SetupResponse(secret, "otpauth://totp/SuaOficina:" + email + "?secret=" + secret + "&issuer=SuaOficina");
    }

    @Transactional
    public RecoveryResponse enable(Long id, String code) {
        User user = lockAdmin(id);
        ensureDisabled(user);
        if (!acceptTotp(user, code)) {
            throw new BusinessException("Código inválido");
        }
        user.setTotpEnabled(true);
        recoveryCodes.deleteAllByUserId(id);
        var codes = new LinkedHashSet<String>();
        while (codes.size() < 10) {
            StringBuilder codeBuilder = new StringBuilder();
            for (int i = 0; i < 10; i++) {
                if (i == 5) {
                    codeBuilder.append('-');
                }
                codeBuilder.append(ALPHABET.charAt(random.nextInt(ALPHABET.length())));
            }
            codes.add(codeBuilder.toString());
        }
        for (String recovery : codes) {
            recoveryCodes.save(TotpRecoveryCode.builder().userId(id)
                    .codeHash(passwordEncoder.encode(normalize(recovery))).createdAt(LocalDateTime.now(clock)).build());
        }
        audit.event("TWO_FACTOR_ENABLED", id, "userId", id);
        return new RecoveryResponse(List.copyOf(codes));
    }

    @Transactional
    public void disable(Long id, String password, String code) {
        User user = lockAdmin(id);
        ensureEnabled(user);
        if (password.getBytes(StandardCharsets.UTF_8).length > 72
                || !passwordEncoder.matches(password, user.getPasswordHash())) {
            throw new BusinessException("Senha atual incorreta");
        }
        if (!acceptCode(user, code)) {
            throw new BusinessException("Código inválido");
        }
        clear(user);
        audit.event("TWO_FACTOR_DISABLED", id, "userId", id);
    }

    @Transactional
    public void reset(Long actorId, Long userId) {
        if (actorId.equals(userId)) {
            throw new BusinessException("Use a desativação da verificação em duas etapas do seu perfil.");
        }
        User user = lock(userId);
        ensureEnabled(user);
        clear(user);
        audit.event("TWO_FACTOR_RESET", actorId, "userId", userId);
    }

    private void clear(User user) {
        user.setTotpEnabled(false);
        user.setTotpSecretEncrypted(null);
        user.setTotpLastStep(null);
        recoveryCodes.deleteAllByUserId(user.getId());
        user.revokeTokens();
        refreshTokens.revokeAll(user.getId(), LocalDateTime.now(clock));
    }

    boolean acceptCode(User user, String code) {
        if (acceptTotp(user, code)) {
            return true;
        }
        if (code == null || code.length() < 10 || code.length() > 11
                || !code.toUpperCase(Locale.ROOT).matches("[A-Z2-9]{5}-?[A-Z2-9]{5}")) {
            return false;
        }
        String normalized = normalize(code);
        for (TotpRecoveryCode recovery : recoveryCodes.findByUserIdAndUsedAtIsNull(user.getId())) {
            if (passwordEncoder.matches(normalized, recovery.getCodeHash())) {
                recovery.setUsedAt(LocalDateTime.now(clock));
                audit.event("TWO_FACTOR_RECOVERY_CODE_USED", user.getId(), "userId", user.getId());
                return true;
            }
        }
        return false;
    }

    private boolean acceptTotp(User user, String code) {
        if (user.getTotpSecretEncrypted() == null) {
            return false;
        }
        Long step = totp.acceptedStep(encryption.decrypt(user.getTotpSecretEncrypted()), code, user.getTotpLastStep());
        if (step == null) {
            return false;
        }
        user.setTotpLastStep(step);
        return true;
    }

    private String normalize(String code) {
        return code == null ? "" : code.replace("-", "").toUpperCase(Locale.ROOT);
    }

    private User lock(Long id) {
        return users.lockById(id).orElseThrow(() -> new ResourceNotFoundException("Usuário não encontrado"));
    }

    private User lockAdmin(Long id) {
        User user = lock(id);
        if (!user.isAdmin() || !user.isEnabled()) {
            throw new ForbiddenOperationException("Acesso negado");
        }
        return user;
    }

    private void ensureDisabled(User user) {
        if (user.isTotpEnabled()) {
            throw new ConflictException("Verificação em duas etapas já está ativa");
        }
    }

    private void ensureEnabled(User user) {
        if (!user.isTotpEnabled()) {
            throw new ConflictException("Verificação em duas etapas não está ativa");
        }
    }

    public record SetupResponse(String secret, String otpauthUri) {
    }

    public record RecoveryResponse(List<String> recoveryCodes) {
    }
}
