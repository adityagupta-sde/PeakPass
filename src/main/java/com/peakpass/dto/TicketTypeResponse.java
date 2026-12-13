package com.peakpass.dto;

import java.time.Instant;

public record TicketTypeResponse(
        Long id,
        String name,
        String description,
        boolean active,
        Instant createdAt,
        Instant updatedAt
) {
}
