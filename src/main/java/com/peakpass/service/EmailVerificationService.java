package com.peakpass.service;

import com.peakpass.config.EmailVerificationProperties;
import com.peakpass.dto.SendVerificationEmailResponse;
import com.peakpass.dto.VerifyEmailResponse;
import com.peakpass.entity.EmailVerificationToken;
import com.peakpass.entity.User;
import com.peakpass.exception.InvalidBookingRequestException;
import com.peakpass.exception.RateLimitExceededException;
import com.peakpass.exception.ReservationExpiredException;
import com.peakpass.exception.ReservationStateException;
import com.peakpass.exception.ResourceNotFoundException;
import com.peakpass.exception.UnauthorizedReservationAccessException;
import com.peakpass.repository.EmailVerificationTokenRepository;
import com.peakpass.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.HexFormat;

@Service
@RequiredArgsConstructor
public class EmailVerificationService {

    private static final SecureRandom SECURE_RANDOM = new SecureRandom();

    private final UserRepository userRepository;
    private final EmailVerificationTokenRepository tokenRepository;
    private final VerificationEmailSender emailSender;
    private final EmailVerificationProperties properties;

    @Transactional
    public SendVerificationEmailResponse sendOtp(Long userId) {
        User user = userRepository.findById(userId)
                .orElseThrow(() -> new ResourceNotFoundException("User not found with id: " + userId));
        if (!user.isActive()) {
            throw new UnauthorizedReservationAccessException("Account has been suspended by an administrator");
        }

        if (user.isEmailVerified()) {
            return new SendVerificationEmailResponse(
                    true,
                    true,
                    maskEmail(user.getEmail()),
                    null,
                    null,
                    "Email verified successfully."
            );
        }

        emailSender.assertConfigured();

        Instant now = Instant.now().truncatedTo(ChronoUnit.MILLIS);
        long cooldownSeconds = Math.max(10L, properties.getVerificationResendCooldownSeconds());
        tokenRepository.findFirstByUserIdOrderByCreatedAtDesc(userId).ifPresent(latest -> {
            Instant nextAllowed = latest.getCreatedAt().plusSeconds(cooldownSeconds);
            if (nextAllowed.isAfter(now)) {
                long waitSeconds = Math.max(1L, Duration.between(now, nextAllowed).toSeconds());
                throw new RateLimitExceededException(
                        "Please wait " + waitSeconds + " seconds before requesting another OTP.");
            }
        });

        int maxPerHour = Math.max(1, properties.getVerificationMaxPerHour());
        long sentLastHour = tokenRepository.countByUserIdAndCreatedAtAfter(userId, now.minusSeconds(3600L));
        if (sentLastHour >= maxPerHour) {
            throw new RateLimitExceededException(
                    "Too many OTP requests. Please try again in an hour.");
        }

        tokenRepository.markAllUnusedAsUsed(userId, now);

        String otpCode = generateSixDigitOtp();
        String otpHash = hashOtp(user.getId(), otpCode, now);
        long ttlMinutes = Math.max(1L, properties.getVerificationTokenTtlMinutes());
        int maxAttempts = Math.max(1, properties.getVerificationMaxAttempts());
        Instant expiresAt = now.plusSeconds(ttlMinutes * 60L);

        EmailVerificationToken otpEntity = EmailVerificationToken.builder()
                .user(user)
                .tokenHash(otpHash)
                .expiresAt(expiresAt)
                .attemptCount(0)
                .maxAttempts(maxAttempts)
                .createdAt(now)
                .build();
        tokenRepository.save(otpEntity);

        emailSender.sendVerificationOtpEmail(user.getEmail(), user.getFullName(), otpCode, ttlMinutes);

        return new SendVerificationEmailResponse(
                false,
                false,
                maskEmail(user.getEmail()),
                expiresAt,
                now.plusSeconds(cooldownSeconds),
                "6-digit verification OTP sent to " + maskEmail(user.getEmail()) + ". Valid for " + ttlMinutes + " minutes."
        );
    }

    @Transactional(noRollbackFor = {
            InvalidBookingRequestException.class,
            ReservationStateException.class,
            ReservationExpiredException.class,
            RateLimitExceededException.class
    })
    public VerifyEmailResponse verifyOtp(Long userId, String rawOtp) {
        User user = userRepository.findById(userId)
                .orElseThrow(() -> new ResourceNotFoundException("User not found with id: " + userId));
        if (!user.isActive()) {
            throw new UnauthorizedReservationAccessException("Account has been suspended by an administrator");
        }
        if (user.isEmailVerified()) {
            return new VerifyEmailResponse(true, "VERIFIED", "Email verified successfully");
        }

        if (rawOtp == null || !rawOtp.trim().matches("^\\d{6}$")) {
            throw new InvalidBookingRequestException("Enter a valid 6-digit OTP.");
        }
        String otp = rawOtp.trim();

        EmailVerificationToken tokenEntity = tokenRepository.findLatestWithUserByUserIdForUpdate(userId)
                .orElseThrow(() -> new InvalidBookingRequestException(
                        "No active OTP found. Click Send OTP to receive a 6-digit verification code."));

        if (tokenEntity.getUsedAt() != null) {
            throw new ReservationStateException(
                    "This OTP is no longer active or was already used. Request a new 6-digit OTP.");
        }

        Instant now = Instant.now().truncatedTo(ChronoUnit.MILLIS);
        if (!tokenEntity.getExpiresAt().isAfter(now)) {
            tokenEntity.setUsedAt(now);
            tokenRepository.save(tokenEntity);
            throw new ReservationExpiredException(
                    "This OTP has expired. Please request a new 6-digit OTP.");
        }

        int maxAttempts = Math.max(1, tokenEntity.getMaxAttempts());
        if (tokenEntity.getAttemptCount() >= maxAttempts) {
            tokenEntity.setUsedAt(now);
            tokenRepository.save(tokenEntity);
            throw new RateLimitExceededException(
                    "Too many incorrect OTP attempts. Please request a new 6-digit OTP.");
        }

        String candidateHash = hashOtp(user.getId(), otp, tokenEntity.getCreatedAt());
        boolean matches = MessageDigest.isEqual(
                candidateHash.getBytes(StandardCharsets.UTF_8),
                tokenEntity.getTokenHash().getBytes(StandardCharsets.UTF_8)
        );

        if (!matches) {
            int nextAttempts = tokenEntity.getAttemptCount() + 1;
            tokenEntity.setAttemptCount(nextAttempts);
            if (nextAttempts >= maxAttempts) {
                tokenEntity.setUsedAt(now);
                tokenRepository.save(tokenEntity);
                throw new RateLimitExceededException(
                        "Too many incorrect OTP attempts. Please request a new 6-digit OTP.");
            }
            tokenRepository.save(tokenEntity);
            int remaining = maxAttempts - nextAttempts;
            throw new InvalidBookingRequestException(
                    "Invalid OTP. " + remaining + " attempt" + (remaining == 1 ? "" : "s") + " remaining.");
        }

        user.setEmailVerified(true);
        userRepository.save(user);

        tokenEntity.setUsedAt(now);
        tokenRepository.save(tokenEntity);
        tokenRepository.markAllUnusedAsUsed(user.getId(), now);

        return new VerifyEmailResponse(true, "VERIFIED", "Email verified successfully");
    }

    private String generateSixDigitOtp() {
        return String.format("%06d", SECURE_RANDOM.nextInt(1_000_000));
    }

    static String hashOtp(Long userId, String otp, Instant createdAt) {
        long millis = createdAt != null ? createdAt.truncatedTo(ChronoUnit.MILLIS).toEpochMilli() : 0L;
        return sha256Hex(userId + ":" + otp + ":" + millis);
    }

    static String sha256Hex(String value) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hashed = digest.digest(value.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(hashed);
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("SHA-256 unavailable", ex);
        }
    }

    private String maskEmail(String email) {
        if (email == null || !email.contains("@")) {
            return "your registered email";
        }
        String[] parts = email.split("@", 2);
        String local = parts[0];
        String maskedLocal = local.length() <= 2
                ? local.charAt(0) + "*"
                : local.substring(0, 2) + "***";
        return maskedLocal + "@" + parts[1];
    }
}
