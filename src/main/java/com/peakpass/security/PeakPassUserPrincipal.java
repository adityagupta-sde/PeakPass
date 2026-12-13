package com.peakpass.security;

import com.peakpass.enums.UserRole;

public record PeakPassUserPrincipal(
        Long userId,
        String email,
        String fullName,
        UserRole role
) {
}
