package com.peakpass.dto;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;

public record HostTicketTierInput(
        Long ticketTypeId,

        @NotBlank(message = "Ticket tier name is required")
        @Size(max = 100, message = "Ticket tier name must not exceed 100 characters")
        String ticketTypeName,

        @Size(max = 500, message = "Description must not exceed 500 characters")
        String description,

        @NotNull(message = "Ticket price is required")
        @DecimalMin(value = "0.00", message = "Ticket price must be zero or greater")
        BigDecimal price,

        @NotNull(message = "Ticket capacity is required")
        @Min(value = 1, message = "Ticket capacity must be at least 1")
        Integer quantity
) {
}
