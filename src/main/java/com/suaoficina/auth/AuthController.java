package com.suaoficina.auth;

import com.suaoficina.audit.AuditLogger;
import com.suaoficina.exception.RateLimitException;
import com.suaoficina.exception.BusinessException;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.HttpHeaders;
import com.suaoficina.exception.InvalidTokenException;
import org.springframework.security.core.AuthenticationException;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import com.suaoficina.exception.GlobalExceptionHandler.ErrorResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.core.task.TaskRejectedException;
import java.util.Map;
import java.util.Locale;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/auth")
@RequiredArgsConstructor
@Tag(name = "Authentication", description = "Authentication endpoints")
public class AuthController {

    private final AuthService authService;
    private final PasswordRecoveryService passwordRecovery;
    private final PasswordResetRateLimiter rateLimiter;

    private final ClientIpResolver clientIps;
    private final AuthRateLimiter authRateLimiter;
    private final AuditLogger auditLogger;
    private final JwtService jwtService;
    private final RefreshCookie refreshCookie;

    @PostMapping("/forgot-password")
    @Operation(summary = "Request password reset", description = "Always returns the same accepted response")
    @ApiResponse(responseCode = "202", description = "Request accepted with a generic message")
    public ResponseEntity<Map<String, String>> forgotPassword(
            @RequestBody ForgotPasswordRequest request, HttpServletRequest servletRequest) {
        String email = request.email() == null || request.email().contains("\r") || request.email().contains("\n")
                ? "" : request.email().trim().toLowerCase(Locale.ROOT);
        if (email.length() > 150) {
            email = "";
        }
        if (rateLimiter.allow(email, clientIps.clientIp(servletRequest)) && !email.isBlank()) {
            try {
                passwordRecovery.requestReset(email);
            } catch (TaskRejectedException ex) {
                return acceptedResetRequest();
            }
        }
        return acceptedResetRequest();
    }

    private ResponseEntity<Map<String, String>> acceptedResetRequest() {
        return ResponseEntity.accepted().body(Map.of(
                "message", "Se o e-mail estiver cadastrado, enviaremos as instruções."));
    }

    @PostMapping("/reset-password")
    @Operation(summary = "Reset password with a single-use link")
    @ApiResponse(responseCode = "204", description = "Password changed", content = @Content)
    @ApiResponse(responseCode = "400", description = "Invalid, expired or used link or invalid password", content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    public ResponseEntity<Void> resetPassword(@Valid @RequestBody ResetPasswordRequest request) {
        passwordRecovery.reset(request);
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/login")
    @Operation(summary = "Log in", description = "Authenticates the user and returns an access token and the mustChangePassword flag, with a refresh token cookie after authentication")
    @ApiResponse(responseCode = "200", description = "Authenticated with refresh cookie or two-factor challenge required", content = @Content(schema = @Schema(oneOf = {AuthResponse.class, ChallengeResponse.class})))
    @ApiResponse(responseCode = "401", description = "Invalid credentials or expired temporary password", content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(responseCode = "429", description = "Too many attempts", content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    public ResponseEntity<?> login(@Valid @RequestBody LoginRequest request, HttpServletRequest servletRequest) {
        String ip = clientIps.clientIp(servletRequest);
        try {
            AuthSession session = authRateLimiter.authenticate(request.email(), ip, () -> authService.login(request));
            if (session.challengeToken() != null) {
                return ResponseEntity.ok(new ChallengeResponse(true, session.challengeToken()));
            }
            auditLogger.event("LOGIN_SUCCESS", session.response().user().id(), "userId", session.response().user().id());
            return refreshCookie.sessionResponse(session);
        } catch (RateLimitException ex) {
            auditLogger.loginIp("LOGIN_BLOCKED", ip);
            throw ex;
        } catch (AuthenticationException | InvalidTokenException ex) {
            auditLogger.loginIp("LOGIN_FAILURE", ip);
            throw ex;
        }
    }

    @PostMapping("/login/2fa")
    public ResponseEntity<AuthResponse> completeTwoFactor(@RequestBody ChallengeRequest request,
            HttpServletRequest servletRequest) {
        String ip = clientIps.clientIp(servletRequest);
        String email = "";
        Long actorId = null;
        String token = request.challengeToken();
        if (token != null && token.length() <= 2048) {
            try {
                var claims = jwtService.extractClaim(token, java.util.function.Function.identity());
                if ("2fa".equals(claims.get("type", String.class)) && claims.getSubject() != null) {
                    email = claims.getSubject();
                    actorId = claims.get("userId", Long.class);
                }
            } catch (io.jsonwebtoken.JwtException | IllegalArgumentException ignored) {
            }
        }
        try {
            AuthSession session = authRateLimiter.authenticate(email, ip, () -> {
                if (token == null || token.length() > 2048 || token.isBlank()) {
                    throw new InvalidTokenException("Desafio de login inválido ou expirado");
                }
                String code = request.code();
                return authService.completeTwoFactor(token, code != null && code.length() <= 32 ? code : null);
            });
            auditLogger.event("LOGIN_SUCCESS", session.response().user().id(), "userId", session.response().user().id());
            return refreshCookie.sessionResponse(session);
        } catch (RateLimitException | InvalidTokenException ex) {
            auditLogger.loginIp("TWO_FACTOR_LOGIN_FAILED", actorId, ip);
            throw ex;
        }
    }

    public record ChallengeResponse(boolean twoFactorRequired, String challengeToken) {
    }

    public record ChallengeRequest(String challengeToken, String code) {
    }

    @PostMapping("/refresh")
    @Operation(summary = "Refresh token", description = "Consumes the refresh cookie and returns a new access token and refresh cookie")
    @ApiResponse(responseCode = "400", description = "Missing or invalid X-Requested-With header", content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(responseCode = "401", description = "Invalid or expired refresh token", content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    public ResponseEntity<AuthResponse> refreshToken(
            @CookieValue(name = "${app.auth.refresh-cookie-name}", required = false) String token,
            @RequestHeader(name = "X-Requested-With", required = false) String requestedWith,
            HttpServletResponse servletResponse) {
        requireAjaxHeader(requestedWith);
        try {
            return refreshCookie.sessionResponse(authService.refreshToken(token));
        } catch (InvalidTokenException ex) {
            servletResponse.addHeader(HttpHeaders.SET_COOKIE, refreshCookie.clear());
            throw ex;
        }
    }

    @PostMapping("/logout")
    @Operation(summary = "Log out", description = "Revokes the refresh cookie when valid and clears it")
    @ApiResponse(responseCode = "204", description = "Logged out", content = @Content)
    @ApiResponse(responseCode = "400", description = "Missing or invalid X-Requested-With header", content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    public ResponseEntity<Void> logout(
            @CookieValue(name = "${app.auth.refresh-cookie-name}", required = false) String token,
            @RequestHeader(name = "X-Requested-With", required = false) String requestedWith) {
        requireAjaxHeader(requestedWith);
        authService.logout(token);
        return ResponseEntity.noContent().header(HttpHeaders.SET_COOKIE, refreshCookie.clear()).build();
    }

    private void requireAjaxHeader(String requestedWith) {
        if (!"XMLHttpRequest".equals(requestedWith)) {
            throw new BusinessException("Cabeçalho obrigatório ausente");
        }
    }
}
