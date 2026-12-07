package com.inventory.manager.security;

import com.inventory.manager.exception.ErrorResponseDto;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;
import tools.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.time.Instant;
import java.time.LocalDateTime;
import java.util.Comparator;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

@Component
public class AuthRateLimitFilter extends OncePerRequestFilter {

    private static final Set<String> RATE_LIMITED_PATHS = Set.of(
            "/api/auth/login",
            "/api/auth/register",
            "/api/auth/refresh",
            "/api/auth/logout"
    );

    private final boolean enabled;
    private final int maxRequests;
    private final long windowSeconds;
    private final int maxTrackedKeys;
    private final ObjectMapper objectMapper;
    private final ConcurrentHashMap<String, WindowState> counters = new ConcurrentHashMap<>();

    @Autowired
    public AuthRateLimitFilter(
            @Value("${app.rate-limit.enabled:true}") boolean enabled,
            @Value("${app.rate-limit.auth-max-requests:20}") int maxRequests,
            @Value("${app.rate-limit.window-seconds:60}") long windowSeconds,
            @Value("${app.rate-limit.max-tracked-keys:10000}") int maxTrackedKeys,
            ObjectMapper objectMapper) {
        this.enabled = enabled;
        this.maxRequests = maxRequests;
        this.windowSeconds = windowSeconds;
        this.maxTrackedKeys = maxTrackedKeys;
        this.objectMapper = objectMapper;
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        return !enabled
                || !"POST".equalsIgnoreCase(request.getMethod())
                || !RATE_LIMITED_PATHS.contains(request.getRequestURI());
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request,
                                    HttpServletResponse response,
                                    FilterChain filterChain) throws ServletException, IOException {
        String key = request.getRemoteAddr() + ":" + request.getRequestURI();
        Instant now = Instant.now();

        if (!counters.containsKey(key) && counters.size() >= maxTrackedKeys) {
            evictExpiredEntries(now);
            if (counters.size() >= maxTrackedKeys) {
                counters.entrySet().stream()
                        .min(Comparator.comparing(e -> e.getValue().windowStart()))
                        .ifPresent(oldest -> counters.remove(oldest.getKey(), oldest.getValue()));
            }
        }

        WindowState state = counters.compute(key, (k, existing) -> {
            if (existing == null || now.isAfter(existing.windowStart().plusSeconds(windowSeconds))) {
                return new WindowState(now, 1);
            }
            return new WindowState(existing.windowStart(), existing.count() + 1);
        });

        if (state.count() > maxRequests) {
            writeTooManyRequests(request, response);
            return;
        }

        filterChain.doFilter(request, response);
    }

    @Scheduled(fixedRateString = "${app.rate-limit.cleanup-ms:60000}")
    public void evictExpiredEntries() {
        evictExpiredEntries(Instant.now());
    }

    void evictExpiredEntries(Instant now) {
        counters.entrySet().removeIf(entry ->
                now.isAfter(entry.getValue().windowStart().plusSeconds(windowSeconds)));
    }

    int trackedKeyCount() {
        return counters.size();
    }

    private void writeTooManyRequests(HttpServletRequest request, HttpServletResponse response) throws IOException {
        response.setStatus(HttpStatus.TOO_MANY_REQUESTS.value());
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        ErrorResponseDto body = new ErrorResponseDto(
                LocalDateTime.now(),
                HttpStatus.TOO_MANY_REQUESTS.value(),
                HttpStatus.TOO_MANY_REQUESTS.getReasonPhrase(),
                "Too many authentication requests. Please try again later.",
                request.getRequestURI()
        );
        response.getWriter().write(objectMapper.writeValueAsString(body));
    }

    private record WindowState(Instant windowStart, int count) {
    }
}
