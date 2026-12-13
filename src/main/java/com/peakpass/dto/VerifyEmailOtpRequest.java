package com.peakpass.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;

public record VerifyEmailOtpRequest(
        @NotBlank(message = "6-digit OTP is required")
        @Pattern(regexp = "^\\d{6}$", message = "Enter a valid 6-digit OTP")
        String otp
) {
}
