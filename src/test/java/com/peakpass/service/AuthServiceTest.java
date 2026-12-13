package com.peakpass.service;

import com.peakpass.config.JwtProperties;
import com.peakpass.dto.AuthResponse;
import com.peakpass.dto.LoginRequest;
import com.peakpass.dto.RegisterRequest;
import com.peakpass.entity.User;
import com.peakpass.enums.UserRole;
import com.peakpass.exception.DuplicateResourceException;
import com.peakpass.exception.InvalidBookingRequestException;
import com.peakpass.exception.UnauthorizedReservationAccessException;
import com.peakpass.repository.UserRepository;
import com.peakpass.security.JwtService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AuthServiceTest {

    @Mock
    private UserRepository userRepository;

    private PasswordEncoder passwordEncoder;
    private JwtService jwtService;
    private AuthService authService;

    @BeforeEach
    void setUp() {
        passwordEncoder = new BCryptPasswordEncoder();
        JwtProperties properties = new JwtProperties();
        properties.setSecret("peakpass-test-jwt-secret-key-at-least-32-bytes");
        properties.setExpirationMs(3_600_000L);
        jwtService = new JwtService(properties);
        UserService userService = new UserService(userRepository);
        authService = new AuthService(userRepository, passwordEncoder, jwtService, userService);
    }

    @Test
    void register_hashesPasswordAndIssuesJwtWithUserRole() {
        when(userRepository.existsByEmailIgnoreCase("new@peakpass.local")).thenReturn(false);
        when(userRepository.save(any(User.class))).thenAnswer(inv -> {
            User u = inv.getArgument(0);
            u.setId(77L);
            return u;
        });

        AuthResponse response = authService.register(
                new RegisterRequest("New User", "New@PeakPass.local", "StrongPass123", "+1-555-0000"));

        assertNotNull(response.token());
        assertEquals("Bearer", response.tokenType());
        assertEquals("new@peakpass.local", response.user().email());
        assertEquals(UserRole.USER, response.user().role());
        assertFalse(response.user().emailVerified());
        assertFalse(response.user().phoneVerified());
        verify(userRepository).save(any(User.class));
    }

    @Test
    void register_rejectsDuplicateEmail() {
        when(userRepository.existsByEmailIgnoreCase("dup@peakpass.local")).thenReturn(true);

        assertThrows(DuplicateResourceException.class, () -> authService.register(
                new RegisterRequest("Dup", "dup@peakpass.local", "StrongPass123", null)));
    }

    @Test
    void login_validatesPasswordAndRejectsBadCredentials() {
        User user = User.builder()
                .id(12L)
                .fullName("Alice")
                .email("alice@peakpass.local")
                .passwordHash(passwordEncoder.encode("CorrectPass99"))
                .role(UserRole.USER)
                .build();

        when(userRepository.findByEmailIgnoreCase("alice@peakpass.local")).thenReturn(Optional.of(user));

        AuthResponse ok = authService.login(new LoginRequest("alice@peakpass.local", "CorrectPass99"));
        assertEquals(12L, ok.user().id());
        assertNotNull(ok.token());

        assertThrows(InvalidBookingRequestException.class,
                () -> authService.login(new LoginRequest("alice@peakpass.local", "WrongPass")));
    }

    @Test
    void login_enforcesTwoEntryPointsForUserAndAdmin() {
        User normalUser = User.builder()
                .id(12L)
                .fullName("Alice")
                .email("alice@peakpass.local")
                .passwordHash(passwordEncoder.encode("CorrectPass99"))
                .role(UserRole.USER)
                .active(true)
                .build();
        User hostUser = User.builder()
                .id(13L)
                .fullName("Host")
                .email("host@peakpass.local")
                .passwordHash(passwordEncoder.encode("CorrectPass99"))
                .role(UserRole.HOST)
                .active(true)
                .build();
        User adminUser = User.builder()
                .id(1L)
                .fullName("Admin")
                .email("admin@peakpass.local")
                .passwordHash(passwordEncoder.encode("AdminPass99"))
                .role(UserRole.ADMIN)
                .active(true)
                .build();

        when(userRepository.findByEmailIgnoreCase("alice@peakpass.local")).thenReturn(Optional.of(normalUser));
        when(userRepository.findByEmailIgnoreCase("host@peakpass.local")).thenReturn(Optional.of(hostUser));
        when(userRepository.findByEmailIgnoreCase("admin@peakpass.local")).thenReturn(Optional.of(adminUser));

        // User Login allows USER and HOST, rejects ADMIN
        assertEquals(UserRole.USER, authService.login(
                new LoginRequest("alice@peakpass.local", "CorrectPass99", UserRole.USER)).user().role());
        assertEquals(UserRole.HOST, authService.login(
                new LoginRequest("host@peakpass.local", "CorrectPass99", UserRole.USER)).user().role());
        assertThrows(UnauthorizedReservationAccessException.class,
                () -> authService.login(new LoginRequest("admin@peakpass.local", "AdminPass99", UserRole.USER)));

        // Admin Login allows only ADMIN, rejects USER and HOST
        assertEquals(UserRole.ADMIN, authService.login(
                new LoginRequest("admin@peakpass.local", "AdminPass99", UserRole.ADMIN)).user().role());
        assertThrows(UnauthorizedReservationAccessException.class,
                () -> authService.login(new LoginRequest("alice@peakpass.local", "CorrectPass99", UserRole.ADMIN)));
        assertThrows(UnauthorizedReservationAccessException.class,
                () -> authService.login(new LoginRequest("host@peakpass.local", "CorrectPass99", UserRole.ADMIN)));
    }
}
