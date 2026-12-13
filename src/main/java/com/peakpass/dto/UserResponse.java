package com.peakpass.dto;

import com.peakpass.enums.UserRole;

import java.time.Instant;

public record UserResponse(
        Long id,
        String fullName,
        String email,
        String phone,
        UserRole role,
        boolean active,
        boolean emailVerified,
        boolean phoneVerified,
        Instant createdAt,
        Instant updatedAt
) {
}
