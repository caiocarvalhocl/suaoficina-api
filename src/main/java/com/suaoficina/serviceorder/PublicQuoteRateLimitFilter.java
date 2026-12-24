package com.suaoficina.serviceorder;

import com.suaoficina.auth.AuthRateLimiter;
import com.suaoficina.auth.ClientIpResolver;
import com.suaoficina.exception.RateLimitException;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.web.filter.OncePerRequestFilter;
import org.springframework.web.servlet.HandlerExceptionResolver;
import java.io.IOException;

@RequiredArgsConstructor
public class PublicQuoteRateLimitFilter extends OncePerRequestFilter {
    private final AuthRateLimiter limiter;
    private final ClientIpResolver ipResolver;
    private final HandlerExceptionResolver resolver;

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        String path = request.getServletPath();
        if (path.isEmpty()) {
            path = org.springframework.web.util.UriUtils.decode(
                    request.getRequestURI().substring(request.getContextPath().length()), java.nio.charset.StandardCharsets.UTF_8);
        }
        return !((request.getMethod().equals("GET") && path.matches("/public/quotes/[^/]+"))
                || (request.getMethod().equals("POST") && path.matches("/public/quotes/[^/]+/(approve|reject)")));
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        response.setHeader("Cache-Control", "no-store");
        response.setHeader("Referrer-Policy", "no-referrer");
        String ip = ipResolver.clientIp(request);
        try {
            limiter.<ServletException, IOException>quoteRequest(ip, () -> {
                chain.doFilter(request, response);
                return response.getStatus();
            });
        } catch (RateLimitException ex) {
            resolver.resolveException(request, response, null, ex);
        }
    }
}
