package com.peakpass.dto;

public record HostOnboardingResponse(
        AuthResponse auth,
        HostApplicationResponse application
) {
}
