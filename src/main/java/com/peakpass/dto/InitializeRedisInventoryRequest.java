package com.peakpass.dto;

import jakarta.validation.constraints.NotNull;

public record InitializeRedisInventoryRequest(
        @NotNull(message = "Event ID is required")
        Long eventId,

        @NotNull(message = "Ticket type ID is required")
        Long ticketTypeId,

        boolean forceReconcile
) {
}
