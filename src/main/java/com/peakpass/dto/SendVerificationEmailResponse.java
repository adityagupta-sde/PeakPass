package com.peakpass.dto;

import java.time.Instant;

public record SendVerificationEmailResponse(
        boolean alreadyVerified,
        boolean emailVerified,
        String maskedEmail,
        Instant expiresAt,
        Instant resendAvailableAt,
        String message
) {
}
