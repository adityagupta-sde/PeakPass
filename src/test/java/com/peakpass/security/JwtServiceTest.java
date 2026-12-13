package com.peakpass.security;

import com.peakpass.config.JwtProperties;
import com.peakpass.entity.User;
import com.peakpass.enums.UserRole;
import io.jsonwebtoken.JwtException;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class JwtServiceTest {

    @Test
    void generateAndParseToken_roundTripsClaims() {
        JwtProperties properties = new JwtProperties();
        properties.setSecret("peakpass-test-jwt-secret-key-at-least-32-bytes");
        properties.setExpirationMs(3_600_000L);
        JwtService jwtService = new JwtService(properties);

        User user = User.builder()
                .id(42L)
                .fullName("Test Admin")
                .email("admin@peakpass.local")
                .role(UserRole.ADMIN)
                .build();

        JwtService.TokenResult generated = jwtService.generateToken(user);
        PeakPassUserPrincipal principal = jwtService.parseAndValidate(generated.token());

        assertEquals(42L, principal.userId());
        assertEquals("admin@peakpass.local", principal.email());
        assertEquals("Test Admin", principal.fullName());
        assertEquals(UserRole.ADMIN, principal.role());
        assertTrue(generated.expiresAt().isAfter(java.time.Instant.now()));
    }

    @Test
    void parseAndValidate_rejectsTamperedToken() {
        JwtProperties properties = new JwtProperties();
        properties.setSecret("peakpass-test-jwt-secret-key-at-least-32-bytes");
        JwtService jwtService = new JwtService(properties);

        User user = User.builder().id(1L).fullName("Alice").email("a@b.com").role(UserRole.USER).build();
        String token = jwtService.generateToken(user).token();

        assertThrows(JwtException.class, () -> jwtService.parseAndValidate(token + "tampered"));
    }
}
