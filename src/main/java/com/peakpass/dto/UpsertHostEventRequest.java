package com.peakpass.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Future;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.time.LocalDateTime;
import java.util.List;

public record UpsertHostEventRequest(
        @NotBlank(message = "Event name is required")
        @Size(max = 200, message = "Event name must not exceed 200 characters")
        String name,

        @Size(max = 2000, message = "Description must not exceed 2000 characters")
        String description,

        @NotBlank(message = "Venue is required")
        @Size(max = 255, message = "Venue must not exceed 255 characters")
        String venue,

        @NotBlank(message = "City is required")
        @Size(max = 100, message = "City must not exceed 100 characters")
        String city,

        @NotNull(message = "Event date is required")
        @Future(message = "Event date must be in the future")
        LocalDateTime eventDate,

        LocalDateTime bookingOpensAt,

        @NotBlank(message = "Category is required")
        @Size(max = 60, message = "Category must not exceed 60 characters")
        String category,

        @Size(max = 500, message = "Banner URL must not exceed 500 characters")
        String bannerUrl,

        Boolean submitForApproval,

        @Valid
        List<HostTicketTierInput> ticketTiers
) {
}
