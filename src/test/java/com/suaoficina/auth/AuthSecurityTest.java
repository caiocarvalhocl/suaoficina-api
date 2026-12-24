package com.suaoficina.auth;

import com.suaoficina.user.UserRepository;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.util.ReflectionTestUtils;
import java.time.Clock;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

class AuthSecurityTest {
    @Test
    void missingUserPerformsDummyPasswordCheck() {
        var users = mock(UserRepository.class);
        var manager = mock(AuthenticationManager.class);
        var encoder = mock(PasswordEncoder.class);
        when(encoder.encode(anyString())).thenReturn("dummy-hash");
        var service = new AuthService(users, mock(JwtService.class), manager, Clock.systemUTC(), encoder, mock(RefreshTokenRepository.class), new com.suaoficina.audit.AuditLogger(org.mockito.Mockito.mock(com.suaoficina.audit.AuditEventWriter.class), java.time.Clock.systemUTC()), mock(TwoFactorService.class));
        service.initializeDummyPasswordHash();
        assertThatThrownBy(() -> service.login(new LoginRequest("missing@test.com", "invalid")))
                .isInstanceOf(BadCredentialsException.class);
        verify(encoder).matches("invalid", "dummy-hash");
        verifyNoInteractions(manager);
    }

    @Test
    void rejectsInvalidLastForwardedAddress() {
        var resolver = new ClientIpResolver();
        ReflectionTestUtils.setField(resolver, "trustForwardedHeaders", true);
        for (String invalid : java.util.List.of("example.com", "999.0.0.1", "127.1", "2001:::1", "")) {
            var request = new MockHttpServletRequest();
            request.setRemoteAddr("192.0.2.2");
            request.addHeader("X-Forwarded-For", "198.51.100.1, " + invalid);
            assertThat(resolver.clientIp(request)).isEqualTo("192.0.2.2");
        }
        var request = new MockHttpServletRequest();
        request.addHeader("X-Forwarded-For", "198.51.100.1");
        request.addHeader("X-Forwarded-For", "forged, 2001:db8::1");
        assertThat(resolver.clientIp(request)).isEqualTo("2001:db8:0:0:0:0:0:1");
    }

    @Test
    void ignoresForwardedIpUnlessEnabledAndAlwaysAcceptsRateLimitedRequests() {
        var recovery = mock(PasswordRecoveryService.class);
        var limiter = mock(PasswordResetRateLimiter.class);
        var resolver = new ClientIpResolver();
        var controller = new AuthController(mock(AuthService.class), recovery, limiter, resolver, mock(AuthRateLimiter.class), new com.suaoficina.audit.AuditLogger(org.mockito.Mockito.mock(com.suaoficina.audit.AuditEventWriter.class), java.time.Clock.systemUTC()), mock(JwtService.class), mock(RefreshCookie.class));
        var request = new MockHttpServletRequest();
        request.setRemoteAddr("192.0.2.2");
        request.addHeader("X-Forwarded-For", "198.51.100.1, 192.0.2.1");
        var body = new ForgotPasswordRequest(" USER@test.com ");
        var limited = controller.forgotPassword(body, request);
        verify(limiter).allow("user@test.com", "192.0.2.2");
        verifyNoInteractions(recovery);
        ReflectionTestUtils.setField(resolver, "trustForwardedHeaders", true);
        when(limiter.allow("user@test.com", "192.0.2.1")).thenReturn(true);
        var accepted = controller.forgotPassword(body, request);
        verify(recovery).requestReset("user@test.com");
        assertThat(limited.getStatusCode().value()).isEqualTo(202);
        assertThat(accepted.getStatusCode()).isEqualTo(limited.getStatusCode());
        assertThat(accepted.getBody()).isEqualTo(limited.getBody());
    }
}
