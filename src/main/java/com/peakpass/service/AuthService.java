package com.peakpass.service;

import com.peakpass.dto.AuthResponse;
import com.peakpass.dto.LoginRequest;
import com.peakpass.dto.RegisterRequest;
import com.peakpass.dto.UserResponse;
import com.peakpass.entity.User;
import com.peakpass.enums.UserRole;
import com.peakpass.exception.DuplicateResourceException;
import com.peakpass.exception.InvalidBookingRequestException;
import com.peakpass.exception.ResourceNotFoundException;
import com.peakpass.exception.UnauthorizedReservationAccessException;
import com.peakpass.repository.UserRepository;
import com.peakpass.security.JwtService;
import lombok.RequiredArgsConstructor;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class AuthService {

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final JwtService jwtService;
    private final UserService userService;

    @Transactional
    public AuthResponse register(RegisterRequest request) {
        String normalizedEmail = request.email().trim().toLowerCase();
        if (userRepository.existsByEmailIgnoreCase(normalizedEmail)) {
            throw new DuplicateResourceException("User already exists with email: " + normalizedEmail);
        }

        User user = User.builder()
                .fullName(request.fullName().trim())
                .email(normalizedEmail)
                .phone(request.phone() != null && !request.phone().isBlank() ? request.phone().trim() : null)
                .passwordHash(passwordEncoder.encode(request.password()))
                .role(UserRole.USER)
                .active(true)
                .emailVerified(false)
                .phoneVerified(false)
                .build();

        User saved = userRepository.save(user);
        JwtService.TokenResult tokenResult = jwtService.generateToken(saved);
        return new AuthResponse(tokenResult.token(), "Bearer", tokenResult.expiresAt(), userService.toResponse(saved));
    }

    @Transactional(readOnly = true)
    public AuthResponse login(LoginRequest request) {
        String normalizedEmail = request.email().trim().toLowerCase();
        User user = userRepository.findByEmailIgnoreCase(normalizedEmail)
                .orElseThrow(() -> new InvalidBookingRequestException("Invalid email or password"));

        if (user.getPasswordHash() == null
                || !passwordEncoder.matches(request.password(), user.getPasswordHash())) {
            throw new InvalidBookingRequestException("Invalid email or password");
        }

        if (!user.isActive()) {
            throw new UnauthorizedReservationAccessException("Account has been suspended by an administrator");
        }

        verifyLoginPortal(request.expectedRole(), user.getRole());

        JwtService.TokenResult tokenResult = jwtService.generateToken(user);
        return new AuthResponse(tokenResult.token(), "Bearer", tokenResult.expiresAt(), userService.toResponse(user));
    }

    private void verifyLoginPortal(UserRole expectedRole, UserRole actualRole) {
        if (expectedRole == null) {
            return;
        }
        if (expectedRole == UserRole.ADMIN && actualRole != UserRole.ADMIN) {
            throw new UnauthorizedReservationAccessException(
                    "Access denied: this account does not have Administrator privileges.");
        }
        if (expectedRole == UserRole.USER && actualRole == UserRole.ADMIN) {
            throw new UnauthorizedReservationAccessException(
                    "Administrator accounts must sign in using the dedicated Admin Login page.");
        }
        if (expectedRole == UserRole.HOST && actualRole != UserRole.HOST) {
            throw new UnauthorizedReservationAccessException(
                    "Access denied: this account has not been upgraded to Host access.");
        }
    }

    @Transactional(readOnly = true)
    public AuthResponse refreshSession(Long userId) {
        User user = userRepository.findById(userId)
                .orElseThrow(() -> new ResourceNotFoundException("User not found with id: " + userId));
        if (!user.isActive()) {
            throw new UnauthorizedReservationAccessException("Account has been suspended by an administrator");
        }
        JwtService.TokenResult tokenResult = jwtService.generateToken(user);
        return new AuthResponse(tokenResult.token(), "Bearer", tokenResult.expiresAt(), userService.toResponse(user));
    }

    @Transactional(readOnly = true)
    public UserResponse currentUser(Long userId) {
        User user = userRepository.findById(userId)
                .orElseThrow(() -> new ResourceNotFoundException("User not found with id: " + userId));
        return userService.toResponse(user);
    }
}
