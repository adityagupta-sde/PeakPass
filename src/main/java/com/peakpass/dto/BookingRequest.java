package com.peakpass.dto;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;

public record BookingRequest(
        @NotNull(message = "User ID is required")
        Long userId,

        @NotNull(message = "Event ID is required")
        Long eventId,

        @NotNull(message = "Ticket type ID is required")
        Long ticketTypeId,

        @NotNull(message = "Quantity is required")
        @Min(value = 1, message = "Quantity must be at least 1")
        Integer quantity
) {
}
