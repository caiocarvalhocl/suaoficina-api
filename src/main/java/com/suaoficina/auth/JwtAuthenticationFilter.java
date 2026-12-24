package com.suaoficina.auth;

import com.suaoficina.user.User;
import com.suaoficina.exception.GlobalExceptionHandler.ErrorResponse;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.lang.NonNull;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.authentication.WebAuthenticationDetailsSource;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.time.Clock;
import java.time.LocalDateTime;

@Component
@RequiredArgsConstructor
public class JwtAuthenticationFilter extends OncePerRequestFilter {

    private final JwtService jwtService;
    private final CustomUserDetailsService userDetailsService;
    private final Clock clock;
    private final ObjectMapper objectMapper;

    @Override
    protected boolean shouldNotFilterAsyncDispatch() {
        return false;
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        String path = request.getServletPath();
        if (path.isEmpty()) {
            path = org.springframework.web.util.UriUtils.decode(
                    request.getRequestURI().substring(request.getContextPath().length()), java.nio.charset.StandardCharsets.UTF_8);
        }
        return (request.getMethod().equals("GET") && path.matches("/public/quotes/[^/]+"))
                || (request.getMethod().equals("POST") && path.matches("/public/quotes/[^/]+/(approve|reject)"));
    }

    @Override
    protected void doFilterInternal(
            @NonNull HttpServletRequest request,
            @NonNull HttpServletResponse response,
            @NonNull FilterChain filterChain) throws ServletException, IOException {

        final String authHeader = request.getHeader("Authorization");
        final String jwt;
        final String userEmail;

        if (authHeader == null || !authHeader.startsWith("Bearer ")) {
            filterChain.doFilter(request, response);
            return;
        }

        jwt = authHeader.substring(7);

        try {
            userEmail = jwtService.extractUsername(jwt);

            if (userEmail != null && SecurityContextHolder.getContext().getAuthentication() == null) {
                User user = this.userDetailsService.loadUserByUsername(userEmail);

                if (jwtService.isTokenValid(jwt, user, jwtService.getTypeAccess())) {
                    if (user.isMustChangePassword() && !allowedDuringPasswordChange(request)) {
                        response.setStatus(403);
                        response.setContentType("application/json");
                        response.setCharacterEncoding("UTF-8");
                        objectMapper.writeValue(response.getWriter(), ErrorResponse.builder()
                                .timestamp(LocalDateTime.now(clock)).status(403).error("Acesso negado")
                                .message("É necessário trocar a senha temporária antes de continuar")
                                .code("PASSWORD_CHANGE_REQUIRED").build());
                        return;
                    }
                    UsernamePasswordAuthenticationToken authToken = new UsernamePasswordAuthenticationToken(
                            user,
                            null,
                            user.getAuthorities());
                    authToken.setDetails(new WebAuthenticationDetailsSource().buildDetails(request));
                    SecurityContextHolder.getContext().setAuthentication(authToken);
                }
            }
        } catch (Exception e) {
            logger.debug("Failed to process JWT token");
        }

        filterChain.doFilter(request, response);
    }

    private boolean allowedDuringPasswordChange(HttpServletRequest request) {
        String path = request.getServletPath();
        if (path.isEmpty()) {
            path = request.getRequestURI().substring(request.getContextPath().length());
        }
        return path.startsWith("/auth/") || path.startsWith("/swagger-ui/")
                || path.startsWith("/api-docs") || path.startsWith("/v3/api-docs")
                || path.equals("/actuator/health") || path.equals("/swagger-ui.html")
                || (path.equals("/users/me") && request.getMethod().equals("GET"))
                || (path.equals("/users/me/password") && request.getMethod().equals("PATCH"));
    }
}
