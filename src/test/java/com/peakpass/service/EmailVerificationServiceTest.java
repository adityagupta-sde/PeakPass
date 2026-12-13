package com.peakpass.service;

import com.peakpass.config.EmailVerificationProperties;
import com.peakpass.dto.SendVerificationEmailResponse;
import com.peakpass.dto.VerifyEmailResponse;
import com.peakpass.entity.EmailVerificationToken;
import com.peakpass.entity.User;
import com.peakpass.enums.UserRole;
import com.peakpass.exception.InvalidBookingRequestException;
import com.peakpass.exception.MailConfigurationException;
import com.peakpass.exception.RateLimitExceededException;
import com.peakpass.exception.ReservationExpiredException;
import com.peakpass.exception.ReservationStateException;
import com.peakpass.repository.EmailVerificationTokenRepository;
import com.peakpass.repository.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class EmailVerificationServiceTest {

    @Mock
    private UserRepository userRepository;
    @Mock
    private EmailVerificationTokenRepository tokenRepository;
    @Mock
    private VerificationEmailSender emailSender;

    private EmailVerificationProperties properties;
    private EmailVerificationService service;

    @BeforeEach
    void setUp() {
        properties = new EmailVerificationProperties();
        properties.setFrom("no-reply@peakpass.in");
        properties.setVerificationTokenTtlMinutes(5L);
        properties.setVerificationResendCooldownSeconds(60L);
        properties.setVerificationMaxAttempts(5);
        properties.setVerificationMaxPerHour(5);
        service = new EmailVerificationService(userRepository, tokenRepository, emailSender, properties);
    }

    @Test
    void sendOtp_failsCleanlyWhenEmailSenderUnconfigured() {
        User user = sampleUnverifiedUser(7L);
        when(userRepository.findById(7L)).thenReturn(Optional.of(user));
        doThrow(new MailConfigurationException("Missing BREVO_API_KEY")).when(emailSender).assertConfigured();

        assertThrows(MailConfigurationException.class, () -> service.sendOtp(7L));
        verify(tokenRepository, never()).save(any());
    }

    @Test
    void sendOtp_invalidatesOldOtpsStoresHashedOtpAndSendsSixDigitCode() {
        User user = sampleUnverifiedUser(7L);
        when(userRepository.findById(7L)).thenReturn(Optional.of(user));
        when(tokenRepository.findFirstByUserIdOrderByCreatedAtDesc(7L)).thenReturn(Optional.empty());
        when(tokenRepository.countByUserIdAndCreatedAtAfter(eq(7L), any())).thenReturn(0L);
        when(tokenRepository.save(any(EmailVerificationToken.class))).thenAnswer(inv -> inv.getArgument(0));

        SendVerificationEmailResponse res = service.sendOtp(7L);

        assertFalse(res.alreadyVerified());
        assertFalse(res.emailVerified());
        assertEquals("ri***@peakpass.local", res.maskedEmail());
        verify(tokenRepository).markAllUnusedAsUsed(eq(7L), any());

        ArgumentCaptor<EmailVerificationToken> entityCaptor = ArgumentCaptor.forClass(EmailVerificationToken.class);
        verify(tokenRepository).save(entityCaptor.capture());

        ArgumentCaptor<String> otpCaptor = ArgumentCaptor.forClass(String.class);
        verify(emailSender).sendVerificationOtpEmail(eq("riya@peakpass.local"), eq("Riya"), otpCaptor.capture(), eq(5L));

        String sentOtp = otpCaptor.getValue();
        assertTrue(sentOtp.matches("^\\d{6}$"));
        assertNotEquals(sentOtp, entityCaptor.getValue().getTokenHash());
        assertEquals(
                EmailVerificationService.hashOtp(7L, sentOtp, entityCaptor.getValue().getCreatedAt()),
                entityCaptor.getValue().getTokenHash()
        );
        assertEquals(5, entityCaptor.getValue().getMaxAttempts());
    }

    @Test
    void sendOtp_enforcesResendCooldown() {
        User user = sampleUnverifiedUser(7L);
        EmailVerificationToken recent = EmailVerificationToken.builder()
                .id(1L)
                .user(user)
                .tokenHash("hash")
                .createdAt(Instant.now().minusSeconds(15))
                .expiresAt(Instant.now().plusSeconds(285))
                .build();

        when(userRepository.findById(7L)).thenReturn(Optional.of(user));
        when(tokenRepository.findFirstByUserIdOrderByCreatedAtDesc(7L)).thenReturn(Optional.of(recent));

        assertThrows(RateLimitExceededException.class, () -> service.sendOtp(7L));
        verify(emailSender, never()).sendVerificationOtpEmail(any(), any(), any(), anyLong());
    }

    @Test
    void sendOtp_returnsAlreadyVerifiedWithoutSending() {
        User user = sampleUnverifiedUser(7L);
        user.setEmailVerified(true);
        when(userRepository.findById(7L)).thenReturn(Optional.of(user));

        SendVerificationEmailResponse res = service.sendOtp(7L);

        assertTrue(res.alreadyVerified());
        assertTrue(res.emailVerified());
        verifyNoInteractions(emailSender, tokenRepository);
    }

    @Test
    void verifyOtp_verifiesValidCodeAndRejectsReuseAndExpiry() {
        User user = sampleUnverifiedUser(7L);
        Instant createdAt = Instant.now().minusSeconds(30).truncatedTo(ChronoUnit.MILLIS);
        String otp = "482913";
        EmailVerificationToken activeOtp = EmailVerificationToken.builder()
                .id(10L)
                .user(user)
                .tokenHash(EmailVerificationService.hashOtp(7L, otp, createdAt))
                .createdAt(createdAt)
                .expiresAt(Instant.now().plusSeconds(270))
                .attemptCount(0)
                .maxAttempts(5)
                .build();

        when(userRepository.findById(7L)).thenReturn(Optional.of(user));
        when(tokenRepository.findLatestWithUserByUserIdForUpdate(7L)).thenReturn(Optional.of(activeOtp));
        when(userRepository.save(any(User.class))).thenAnswer(inv -> inv.getArgument(0));
        when(tokenRepository.save(any(EmailVerificationToken.class))).thenAnswer(inv -> inv.getArgument(0));

        VerifyEmailResponse ok = service.verifyOtp(7L, otp);
        assertTrue(ok.verified());
        assertEquals("Email verified successfully", ok.message());
        assertTrue(user.isEmailVerified());
        assertNotNull(activeOtp.getUsedAt());

        // Reset flag in test fixture to ensure token-level reuse guard rejects usedAt != null
        user.setEmailVerified(false);
        assertThrows(ReservationStateException.class, () -> service.verifyOtp(7L, otp));

        EmailVerificationToken expiredOtp = EmailVerificationToken.builder()
                .id(11L)
                .user(user)
                .tokenHash(EmailVerificationService.hashOtp(7L, "999111", createdAt))
                .createdAt(createdAt)
                .expiresAt(Instant.now().minusSeconds(10))
                .attemptCount(0)
                .maxAttempts(5)
                .build();
        when(tokenRepository.findLatestWithUserByUserIdForUpdate(7L)).thenReturn(Optional.of(expiredOtp));
        assertThrows(ReservationExpiredException.class, () -> service.verifyOtp(7L, "999111"));
    }

    @Test
    void verifyOtp_blocksAfterFiveIncorrectAttempts() {
        User user = sampleUnverifiedUser(7L);
        Instant createdAt = Instant.now().minusSeconds(20).truncatedTo(ChronoUnit.MILLIS);
        EmailVerificationToken activeOtp = EmailVerificationToken.builder()
                .id(12L)
                .user(user)
                .tokenHash(EmailVerificationService.hashOtp(7L, "123456", createdAt))
                .createdAt(createdAt)
                .expiresAt(Instant.now().plusSeconds(280))
                .attemptCount(0)
                .maxAttempts(5)
                .build();

        when(userRepository.findById(7L)).thenReturn(Optional.of(user));
        when(tokenRepository.findLatestWithUserByUserIdForUpdate(7L)).thenReturn(Optional.of(activeOtp));
        when(tokenRepository.save(any(EmailVerificationToken.class))).thenAnswer(inv -> inv.getArgument(0));

        for (int attempt = 1; attempt <= 4; attempt++) {
            assertThrows(InvalidBookingRequestException.class, () -> service.verifyOtp(7L, "000000"));
            assertEquals(attempt, activeOtp.getAttemptCount());
        }

        // 5th wrong attempt triggers lockout and invalidates OTP
        assertThrows(RateLimitExceededException.class, () -> service.verifyOtp(7L, "000000"));
        assertEquals(5, activeOtp.getAttemptCount());
        assertNotNull(activeOtp.getUsedAt());
        assertFalse(user.isEmailVerified());
    }

    @Test
    void verifyOtp_preventsUserFromVerifyingAnotherUsersOtp() {
        User attacker = sampleUnverifiedUser(99L);
        when(userRepository.findById(99L)).thenReturn(Optional.of(attacker));
        when(tokenRepository.findLatestWithUserByUserIdForUpdate(99L)).thenReturn(Optional.empty());

        assertThrows(InvalidBookingRequestException.class, () -> service.verifyOtp(99L, "123456"));
        assertFalse(attacker.isEmailVerified());
    }

    private User sampleUnverifiedUser(Long id) {
        return User.builder()
                .id(id)
                .fullName("Riya")
                .email("riya@peakpass.local")
                .role(UserRole.USER)
                .active(true)
                .emailVerified(false)
                .build();
    }
}
