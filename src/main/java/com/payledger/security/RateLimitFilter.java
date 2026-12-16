package com.payledger.security;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.HttpStatus;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.time.Duration;
import java.time.Instant;

@Slf4j
@RequiredArgsConstructor
public class RateLimitFilter extends OncePerRequestFilter {

    private static final long WINDOW_SECONDS = 60;

    private final StringRedisTemplate redis;
    private final int apiLimit;
    private final int authLimit;

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response,
                                    FilterChain chain) throws ServletException, IOException {
        boolean authEndpoint = request.getRequestURI().startsWith("/api/v1/auth/");
        int limit = authEndpoint ? authLimit : apiLimit;
        long window = Instant.now().getEpochSecond() / WINDOW_SECONDS;
        String key = "rl:" + (authEndpoint ? "auth" : "api") + ":" + caller(request, authEndpoint) + ":" + window;

        try {
            Long count = redis.opsForValue().increment(key);
            if (count != null && count == 1) {
                redis.expire(key, Duration.ofSeconds(WINDOW_SECONDS + 10));
            }
            if (count != null && count > limit) {
                long retryAfter = WINDOW_SECONDS - (Instant.now().getEpochSecond() % WINDOW_SECONDS);
                response.setStatus(HttpStatus.TOO_MANY_REQUESTS.value());
                response.setHeader("Retry-After", String.valueOf(retryAfter));
                response.setContentType("application/json");
                response.getWriter().write("{\"error\":\"Too many requests\"}");
                return;
            }
        } catch (RuntimeException e) {
            // Fail open: a Redis outage must not take payments down.
            log.warn("Rate limiter unavailable, allowing request: {}", e.getMessage());
        }

        chain.doFilter(request, response);
    }

    private String caller(HttpServletRequest request, boolean authEndpoint) {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (!authEndpoint && auth != null && auth.isAuthenticated()
                && !(auth instanceof AnonymousAuthenticationToken)) {
            return "user:" + auth.getName();
        }
        return "ip:" + request.getRemoteAddr();
    }
}