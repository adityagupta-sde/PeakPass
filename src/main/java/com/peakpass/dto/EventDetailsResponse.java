package com.peakpass.dto;

import com.peakpass.enums.EventStatus;

import java.time.Instant;
import java.time.LocalDateTime;
import java.util.List;

public record EventDetailsResponse(
        Long id,
        String name,
        String description,
        String venue,
        String city,
        LocalDateTime eventDate,
        LocalDateTime bookingOpensAt,
        EventStatus status,
        String category,
        String bannerUrl,
        boolean featured,
        String hostName,
        String rejectionReason,
        Integer totalCapacity,
        Integer availableTickets,
        boolean bookable,
        String bookingState,
        String primaryTag,
        String urgencyTag,
        List<InventoryAvailabilityResponse> inventories,
        Instant createdAt,
        Instant updatedAt
) {
}
