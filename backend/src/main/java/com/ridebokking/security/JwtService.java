package com.ridebokking.security;

import com.ridebokking.config.AppProperties;
import com.ridebokking.user.Role;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Arrays;
import java.util.Date;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import javax.crypto.SecretKey;
import org.springframework.stereotype.Service;

/** Creates and checks short-lived access tokens (JWT, HMAC-SHA512). */
@Service
public class JwtService {

    private final SecretKey key;
    private final int accessMinutes;

    public JwtService(AppProperties props) {
        String secret = props.jwt().secret();
        if (secret == null || secret.length() < 64) {
            throw new IllegalStateException("RB_JWT_SECRET must be set and at least 64 characters long");
        }
        if (!props.isTesting() && secret.startsWith("testing-only")) {
            throw new IllegalStateException("The testing JWT key must not be used outside the testing environment");
        }
        this.key = Keys.hmacShaKeyFor(secret.getBytes(StandardCharsets.UTF_8));
        this.accessMinutes = props.jwt().accessMinutes();
    }

    public String createAccessToken(Long userId, Set<Role> roles, UUID sessionId) {
        Instant now = Instant.now();
        return Jwts.builder()
                .subject(String.valueOf(userId))
                .claim("roles", roles.stream().map(Enum::name).sorted().collect(Collectors.joining(",")))
                .claim("sid", sessionId.toString())
                .issuedAt(Date.from(now))
                .expiration(Date.from(now.plusSeconds(accessMinutes * 60L)))
                .signWith(key)
                .compact();
    }

    public int accessSeconds() { return accessMinutes * 60; }

    /** Returns null when the token is missing, expired or tampered. */
    public AuthUser parse(String token) {
        try {
            Claims c = Jwts.parser().verifyWith(key).build().parseSignedClaims(token).getPayload();
            String rolesCsv = c.get("roles", String.class);
            Set<Role> roles = rolesCsv == null || rolesCsv.isBlank() ? Set.of()
                    : Arrays.stream(rolesCsv.split(",")).map(Role::valueOf).collect(Collectors.toSet());
            return new AuthUser(Long.valueOf(c.getSubject()), roles, UUID.fromString(c.get("sid", String.class)));
        } catch (JwtException | IllegalArgumentException e) {
            return null;
        }
    }

    public static List<String> authorities(Set<Role> roles) {
        return roles.stream().map(r -> "ROLE_" + r.name()).toList();
    }
}
