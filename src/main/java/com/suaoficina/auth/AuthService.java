package com.suaoficina.auth;

import com.suaoficina.audit.AuditLogger;
import io.jsonwebtoken.Claims;
import org.springframework.transaction.annotation.Transactional;
import com.suaoficina.exception.InvalidTokenException;
import com.suaoficina.user.User;
import com.suaoficina.user.UserRepository;
import com.suaoficina.user.UserResponse;
import com.suaoficina.user.Role;
import io.jsonwebtoken.JwtException;
import lombok.RequiredArgsConstructor;
import jakarta.annotation.PostConstruct;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.stereotype.Service;
import java.time.Clock;
import java.time.LocalDateTime;

@Service
@RequiredArgsConstructor
public class AuthService {
    private final UserRepository userRepository;
    private final JwtService jwtService;
    private final AuthenticationManager authenticationManager;
    private final Clock clock;
    private final PasswordEncoder passwordEncoder;
    private final RefreshTokenRepository refreshTokens;
    private final AuditLogger auditLogger;
    private final TwoFactorService twoFactorService;
    private String dummyPasswordHash;

    @PostConstruct
    void initializeDummyPasswordHash() {
        dummyPasswordHash = passwordEncoder.encode("dummy-password-for-timing");
    }

    @Transactional
    public AuthSession login(LoginRequest request) {
        if (userRepository.lockByEmail(request.email()).isEmpty()) {
            passwordEncoder.matches(request.password(), dummyPasswordHash);
            throw new BadCredentialsException("Credenciais inválidas");
        }
        var authentication = authenticationManager.authenticate(
                new UsernamePasswordAuthenticationToken(request.email(), request.password()));
        User user = (User) authentication.getPrincipal();
        checkTemporaryPassword(user);
        if (user.isTotpEnabled()) {
            return new AuthSession(null, null, jwtService.generateChallengeToken(user));
        }
        return issueSession(user);
    }

    @Transactional
    public AuthSession completeTwoFactor(String token, String code) {
        User user;
        try {
            String email = jwtService.extractUsername(token);
            user = userRepository.lockByEmail(email).orElseThrow(this::invalidChallenge);
            if (!user.isTotpEnabled() || !jwtService.isTokenValid(token, user, "2fa")
                    || !user.getId().equals(jwtService.extractClaim(token, claims -> claims.get("userId", Long.class)))) {
                throw invalidChallenge();
            }
        } catch (JwtException | IllegalArgumentException ex) {
            throw invalidChallenge();
        }
        checkTemporaryPassword(user);
        if (!twoFactorService.acceptCode(user, code)) {
            throw new InvalidTokenException("Código inválido");
        }
        auditLogger.event("TWO_FACTOR_LOGIN_SUCCESS", user.getId(), "userId", user.getId());
        return issueSession(user);
    }

    private InvalidTokenException invalidChallenge() {
        return new InvalidTokenException("Desafio de login inválido ou expirado");
    }

    private void checkTemporaryPassword(User user) {
        if (user.temporaryPasswordExpired(LocalDateTime.now(clock))) {
            throw new InvalidTokenException("Senha temporária expirada. Peça ao administrador um novo envio.");
        }
    }

    @Transactional
    public AuthSession startSession(User user) {
        checkTemporaryPassword(user);
        return issueSession(user);
    }

    private AuthSession issueSession(User user) {
        String refresh = jwtService.generateRefreshToken(user);
        refreshTokens.save(RefreshToken.builder().userId(user.getId())
                .tokenId(jwtService.extractClaim(refresh, Claims::getId))
                .createdAt(LocalDateTime.now(clock))
                .expiresAt(LocalDateTime.ofInstant(jwtService.extractClaim(refresh, Claims::getExpiration).toInstant(), clock.getZone()))
                .build());
        AuthResponse response = AuthResponse.builder()
                .token(jwtService.generateToken(user))
                .type("Bearer")
                .expiresIn(jwtService.getJwtExpiration())
                .mustChangePassword(user.isMustChangePassword()).user(UserResponse.fromEntity(user, user.getRole() == Role.ADMIN))
                .build();
        return new AuthSession(response, refresh, null);
    }

    @Transactional(noRollbackFor = InvalidTokenException.class)
    public AuthSession refreshToken(String refreshToken) {
        if (refreshToken == null || refreshToken.isBlank() || refreshToken.length() > 2048) {
            throw invalidRefresh();
        }
        String tokenId = refreshTokenId(refreshToken);
        User user = validateRefresh(refreshToken);
        if (tokenId == null) {
            throw invalidRefresh();
        }
        RefreshToken stored = refreshTokens.findByTokenIdAndUserId(tokenId, user.getId())
                .orElseThrow(this::invalidRefresh);
        if (stored.getRevokedAt() != null) {
            throw invalidRefresh();
        }
        LocalDateTime now = LocalDateTime.now(clock);
        if (stored.getUsedAt() != null) {
            revokeForReuse(user, now);
        }
        checkTemporaryPassword(user);
        if (refreshTokens.consume(tokenId, now) != 1) {
            revokeForReuse(user, now);
        }
        return issueSession(user);
    }

    private void revokeForReuse(User user, LocalDateTime now) {
        user.revokeTokens();
        refreshTokens.revokeAll(user.getId(), now);
        auditLogger.event("REFRESH_REUSE_DETECTED", auditLogger.actor(), "userId", user.getId());
        throw new InvalidTokenException("Sessão inválida. Faça login novamente.");
    }

    @Transactional
    public void logout(String refreshToken) {
        if (refreshToken == null || refreshToken.isBlank() || refreshToken.length() > 2048) {
            return;
        }
        User user;
        String tokenId;
        try {
            tokenId = refreshTokenId(refreshToken);
            user = validateRefresh(refreshToken);
        } catch (InvalidTokenException ex) {
            return;
        }
        if (tokenId != null) {
            refreshTokens.revoke(tokenId, user.getId(), LocalDateTime.now(clock));
        }
    }

    private String refreshTokenId(String token) {
        try {
            return jwtService.extractClaim(token, Claims::getId);
        } catch (JwtException | IllegalArgumentException ex) {
            throw invalidRefresh();
        }
    }

    private User validateRefresh(String token) {
        try {
            String email = jwtService.extractUsername(token);
            User user = userRepository.lockByEmail(email).orElseThrow(this::invalidRefresh);
            if (!jwtService.isTokenValid(token, user, jwtService.getTypeRefresh())) {
                throw invalidRefresh();
            }
            return user;
        } catch (JwtException | IllegalArgumentException ex) {
            throw invalidRefresh();
        }
    }

    private InvalidTokenException invalidRefresh() {
        return new InvalidTokenException("Token de renovação inválido ou expirado");
    }
}
