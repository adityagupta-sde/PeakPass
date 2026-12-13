package com.peakpass.dto;

import com.peakpass.enums.HostApplicationStatus;

import java.time.Instant;

public record HostApplicationResponse(
        Long id,
        Long userId,
        String userEmail,
        String userFullName,
        String organizerName,
        String organizationName,
        String contactEmail,
        String contactPhone,
        String websiteOrSocial,
        String logoUrl,
        String bio,
        HostApplicationStatus status,
        String rejectionReason,
        String reviewedByEmail,
        Instant reviewedAt,
        Instant createdAt,
        Instant updatedAt
) {
}
