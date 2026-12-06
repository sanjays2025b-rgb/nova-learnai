package com.capilearnai.security;

import com.capilearnai.config.AppProperties;
import com.capilearnai.user.Role;
import com.capilearnai.user.User;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.MalformedJwtException;
import io.jsonwebtoken.security.Keys;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.util.Date;

/** Issues and verifies HMAC-SHA signed JWT access tokens. */
@Service
public class JwtService {

    private static final Logger log = LoggerFactory.getLogger(JwtService.class);
    static final int MIN_SECRET_BYTES = 32;

    private final SecretKey key;
    private final Duration lifetime;

    public JwtService(AppProperties properties) {
        AppProperties.Jwt jwt = properties.jwt();
        String secret = jwt == null ? null : jwt.secret();
        byte[] keyBytes;
        if (secret == null || secret.isBlank()) {
            keyBytes = new byte[64];
            new SecureRandom().nextBytes(keyBytes);
            log.warn("JWT_SECRET is not set. Using a random signing key: sessions will be invalidated on every restart. "
                    + "Set JWT_SECRET (at least {} characters) for any shared or production environment.", MIN_SECRET_BYTES);
        } else {
            keyBytes = secret.getBytes(StandardCharsets.UTF_8);
            if (keyBytes.length < MIN_SECRET_BYTES) {
                throw new IllegalStateException("JWT_SECRET must be at least " + MIN_SECRET_BYTES + " bytes long.");
            }
        }
        this.key = Keys.hmacShaKeyFor(keyBytes);
        long minutes = jwt == null || jwt.expirationMinutes() <= 0 ? 720 : jwt.expirationMinutes();
        this.lifetime = Duration.ofMinutes(minutes);
    }

    public record IssuedToken(String token, Instant expiresAt) {
    }

    public IssuedToken issue(User user) {
        Instant now = Instant.now();
        Instant expiresAt = now.plus(lifetime);
        String token = Jwts.builder()
                .subject(String.valueOf(user.getId()))
                .claim("username", user.getUsername())
                .claim("name", user.getFullName())
                .claim("role", user.getRole().name())
                .issuedAt(Date.from(now))
                .expiration(Date.from(expiresAt))
                .signWith(key)
                .compact();
        return new IssuedToken(token, expiresAt);
    }

    /**
     * Verifies signature and expiry and returns the principal.
     *
     * @throws JwtException or IllegalArgumentException when the token is invalid
     */
    public AuthenticatedUser verify(String token) {
        Claims claims = Jwts.parser().verifyWith(key).build().parseSignedClaims(token).getPayload();
        String roleName = claims.get("role", String.class);
        if (claims.getSubject() == null || roleName == null) {
            throw new MalformedJwtException("Token is missing required claims");
        }
        Long id = Long.valueOf(claims.getSubject());
        Role role = Role.valueOf(roleName);
        return new AuthenticatedUser(id, claims.get("username", String.class), claims.get("name", String.class), role);
    }
}
