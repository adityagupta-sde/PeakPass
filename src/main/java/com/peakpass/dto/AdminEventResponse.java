package com.peakpass.dto;

import com.peakpass.enums.EventStatus;

import java.time.Instant;
import java.time.LocalDateTime;
import java.util.List;

public record AdminEventResponse(
        Long id,
        String name,
        String description,
        String venue,
        String city,
        LocalDateTime eventDate,
        EventStatus status,
        String category,
        String bannerUrl,
        boolean featured,
        Long hostId,
        String hostName,
        String hostEmail,
        String rejectionReason,
        int totalCapacity,
        int availableTickets,
        int ticketsSold,
        List<InventoryAvailabilityResponse> inventories,
        Instant createdAt,
        Instant updatedAt
) {
}
