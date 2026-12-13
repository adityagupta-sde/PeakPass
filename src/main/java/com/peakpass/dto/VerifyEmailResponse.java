package com.peakpass.dto;

public record VerifyEmailResponse(
        boolean verified,
        String status,
        String message
) {
}
