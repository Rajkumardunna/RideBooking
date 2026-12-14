package com.ridebokking.security;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Simple per-IP limit (token bucket). Login/OTP endpoints get a strict limit; other APIs a wider one.
 * Kept in memory: with several backend servers, use Redis instead (see docs/12_Security_Documentation.md).
 * The client address is {@code getRemoteAddr()}: behind Render's proxy, the dev and production profiles set
 * {@code server.forward-headers-strategy: native}, so Tomcat replaces it with the X-Forwarded-For client address
 * only when the request came through a trusted internal proxy (gap C5).
 */
@Component
public class RateLimitFilter extends OncePerRequestFilter {

    private static final int AUTH_PER_MINUTE = 20;
    private static final int API_PER_MINUTE = 600;

    private final Map<String, Bucket> buckets = new ConcurrentHashMap<>();

    private static final class Bucket {
        double tokens;
        long lastNanos;
        final int perMinute;
        Bucket(int perMinute) { this.perMinute = perMinute; this.tokens = perMinute; this.lastNanos = System.nanoTime(); }
        synchronized boolean take() {
            long now = System.nanoTime();
            tokens = Math.min(perMinute, tokens + (now - lastNanos) / 60_000_000_000.0 * perMinute);
            lastNanos = now;
            if (tokens >= 1) { tokens -= 1; return true; }
            return false;
        }
    }

    @Override
    protected void doFilterInternal(HttpServletRequest req, HttpServletResponse res, FilterChain chain)
            throws ServletException, IOException {
        String path = req.getRequestURI();
        if (!path.startsWith("/api/")) { chain.doFilter(req, res); return; }
        boolean auth = path.startsWith("/api/auth/") || path.startsWith("/api/dev/");
        String key = (auth ? "A:" : "G:") + req.getRemoteAddr();
        if (buckets.size() > 50_000) buckets.clear(); // memory safety
        Bucket b = buckets.computeIfAbsent(key, k -> new Bucket(auth ? AUTH_PER_MINUTE : API_PER_MINUTE));
        if (!b.take()) {
            res.setStatus(429);
            res.setContentType("application/json");
            res.getWriter().write("{\"code\":\"TOO_MANY_REQUESTS\",\"message\":\"Too many requests. Please wait a minute and try again.\"}");
            return;
        }
        chain.doFilter(req, res);
    }

    /** Used by tests to start from a clean state. */
    public void reset() { buckets.clear(); }
}
