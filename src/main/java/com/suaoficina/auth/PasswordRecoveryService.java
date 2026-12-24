package com.suaoficina.auth;

import com.suaoficina.audit.AuditLogger;
import com.suaoficina.exception.BusinessException;
import com.suaoficina.mail.PasswordEmailService;
import com.suaoficina.user.User;
import com.suaoficina.user.UserRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Async;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.LocalDateTime;
import java.util.Base64;
import java.util.HexFormat;

@Service
@RequiredArgsConstructor
@Slf4j
public class PasswordRecoveryService {
    private final UserRepository users;
    private final PasswordResetTokenRepository tokens;
    private final RefreshTokenRepository refreshTokens;
    private final PasswordEncoder encoder;
    private final PasswordEmailService emails;
    private final Clock clock;
    private final TransactionTemplate transactions;
    private final AuditLogger auditLogger;
    private final SecureRandom random = new SecureRandom();

    @Value("${app.security.password-reset-minutes}")
    private long resetMinutes;

    @Async
    public void requestReset(String email) {
        try {
            byte[] bytes = new byte[32];
            random.nextBytes(bytes);
            String token = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
            User user = transactions.execute(status -> issueToken(email, hash(token)));
            if (user != null) {
                emails.resetPassword(user, token, resetMinutes);
            }
        } catch (RuntimeException ex) {
            log.warn("Falha no processamento de e-mail de recuperação");
        }
    }

    private User issueToken(String email, String hash) {
        User user = users.lockByEmail(email).filter(User::isEnabled).orElse(null);
        if (user == null) {
            return null;
        }
        LocalDateTime now = LocalDateTime.now(clock);
        var activeTokens = tokens.findByUserIdAndUsedAtIsNullAndExpiresAtAfterOrderByCreatedAtAscIdAsc(
                user.getId(), now);
        for (int i = 0; i < activeTokens.size() - 2; i++) {
            activeTokens.get(i).setUsedAt(now);
        }
        tokens.save(PasswordResetToken.builder().userId(user.getId()).tokenHash(hash)
                .createdAt(now).expiresAt(now.plusMinutes(resetMinutes)).build());
        return user;
    }

    @Transactional
    public void reset(ResetPasswordRequest request) {
        if (request.token() == null || request.token().isBlank()) {
            throw invalidLink();
        }
        String hash = hash(request.token());
        Long userId = tokens.findUserIdByHash(hash).orElseThrow(this::invalidLink);
        User user = users.lockById(userId).filter(User::isEnabled).orElseThrow(this::invalidLink);
        LocalDateTime now = LocalDateTime.now(clock);
        if (tokens.consume(hash, now) != 1) {
            throw invalidLink();
        }
        if (encoder.matches(request.newPassword(), user.getPasswordHash())) {
            throw new BusinessException("A nova senha deve ser diferente da atual");
        }
        if (request.newPassword().equalsIgnoreCase(user.getEmail())) {
            throw new BusinessException("A nova senha deve ser diferente do e-mail.");
        }
        user.setPasswordHash(encoder.encode(request.newPassword()));
        user.clearTemporaryPassword();
        user.revokeTokens();
        refreshTokens.revokeAll(user.getId(), now);
        auditLogger.event("PASSWORD_CHANGED", auditLogger.actor(), "userId", user.getId(), "origem", AuditLogger.PasswordOrigin.RESET);
        auditLogger.event("PASSWORD_RESET_COMPLETED", auditLogger.actor(), "userId", user.getId());
    }

    private BusinessException invalidLink() {
        return new BusinessException("Link inválido ou expirado.");
    }

    private String hash(String token) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest(token.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("SHA-256 indisponível", ex);
        }
    }
}
