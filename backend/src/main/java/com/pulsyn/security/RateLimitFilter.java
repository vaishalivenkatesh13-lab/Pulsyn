package com.pulsyn.security;

import com.pulsyn.config.PulsynProperties;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.time.Instant;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

@Component
public class RateLimitFilter extends OncePerRequestFilter {

    private final int maxPerMinute;
    private final Map<String, WindowCounter> counters = new ConcurrentHashMap<>();

    public RateLimitFilter(PulsynProperties properties) {
        this.maxPerMinute = Math.max(30, properties.getSecurity().getRateLimitPerMinute());
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        String path = request.getRequestURI();
        return path.startsWith("/ws/") || path.startsWith("/actuator/") || path.startsWith("/swagger-ui") || path.startsWith("/v3/api-docs");
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain filterChain)
            throws ServletException, IOException {
        String path = request.getRequestURI();
        boolean isAuth = path.startsWith("/api/auth/");
        int limit = isAuth ? Math.min(30, maxPerMinute) : maxPerMinute;
        String key = (isAuth ? "auth:" : "api:") + resolveClientKey(request);

        long minuteBucket = Instant.now().getEpochSecond() / 60L;
        WindowCounter counter = counters.compute(key, (k, existing) -> {
            if (existing == null || existing.bucket != minuteBucket) {
                return new WindowCounter(minuteBucket, new AtomicInteger(1));
            }
            existing.count.incrementAndGet();
            return existing;
        });

        if (counters.size() > 5000) {
            counters.entrySet().removeIf(e -> e.getValue().bucket < minuteBucket - 1);
        }

        int current = counter.count.get();
        if (current > limit) {
            response.setStatus(429);
            response.setContentType(MediaType.APPLICATION_JSON_VALUE);
            response.getWriter().write("{\"status\":429,\"error\":\"RATE_LIMIT_EXCEEDED\",\"message\":\"Too many requests. Please try again in a minute.\"}");
            return;
        }
        filterChain.doFilter(request, response);
    }

    private String resolveClientKey(HttpServletRequest request) {
        String forwarded = request.getHeader("X-Forwarded-For");
        if (forwarded != null && !forwarded.isBlank()) {
            return forwarded.split(",")[0].trim();
        }
        String agentKey = request.getHeader("X-Agent-Key");
        if (agentKey != null && !agentKey.isBlank()) {
            String prefix = ApiKeyUtil.extractPrefix(agentKey);
            if (prefix != null) return "agent:" + prefix;
        }
        return request.getRemoteAddr();
    }

    private record WindowCounter(long bucket, AtomicInteger count) {}
}
