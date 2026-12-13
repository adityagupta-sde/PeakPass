package com.peakpass.dto;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;

import java.math.BigDecimal;

public record AddInventoryRequest(
        @NotNull(message = "Event ID is required")
        Long eventId,

        @NotNull(message = "Ticket type ID is required")
        Long ticketTypeId,

        @NotNull(message = "Price is required")
        @DecimalMin(value = "0.00", message = "Price must be zero or greater")
        BigDecimal price,

        @Min(value = 1, message = "Quantity must be at least 1")
        Integer quantity
) {
}
