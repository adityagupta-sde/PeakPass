package com.peakpass.security;

import com.peakpass.config.JwtProperties;
import com.peakpass.entity.User;
import com.peakpass.enums.UserRole;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Date;

@Service
@RequiredArgsConstructor
public class JwtService {

    private static final int MIN_SECRET_BYTES = 32;

    private final JwtProperties properties;

    public record TokenResult(String token, Instant expiresAt) {
    }

    public TokenResult generateToken(User user) {
        SecretKey key = signingKey();
        Instant now = Instant.now();
        Instant expiresAt = now.plusMillis(Math.max(60_000L, properties.getExpirationMs()));

        String token = Jwts.builder()
                .subject(user.getEmail())
                .claim("userId", user.getId())
                .claim("fullName", user.getFullName())
                .claim("role", user.getRole().name())
                .issuedAt(Date.from(now))
                .expiration(Date.from(expiresAt))
                .signWith(key)
                .compact();

        return new TokenResult(token, expiresAt);
    }

    public PeakPassUserPrincipal parseAndValidate(String token) {
        Claims claims = Jwts.parser()
                .verifyWith(signingKey())
                .build()
                .parseSignedClaims(token)
                .getPayload();

        Number userIdNum = claims.get("userId", Number.class);
        if (userIdNum == null) {
            throw new JwtException("Missing userId claim");
        }
        String roleStr = claims.get("role", String.class);
        UserRole role = UserRole.fromClaim(roleStr);
        String fullName = claims.get("fullName", String.class);

        return new PeakPassUserPrincipal(
                userIdNum.longValue(),
                claims.getSubject(),
                fullName != null ? fullName : claims.getSubject(),
                role
        );
    }

    private SecretKey signingKey() {
        String secret = properties.getSecret();
        if (secret == null || secret.getBytes(StandardCharsets.UTF_8).length < MIN_SECRET_BYTES) {
            throw new IllegalStateException(
                    "JWT_SECRET environment variable must be configured with at least 32 characters");
        }
        return Keys.hmacShaKeyFor(secret.getBytes(StandardCharsets.UTF_8));
    }
}
