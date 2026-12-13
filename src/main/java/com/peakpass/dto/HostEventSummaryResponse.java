package com.peakpass.dto;

import com.peakpass.enums.EventStatus;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDateTime;
import java.util.List;

public record HostEventSummaryResponse(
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
        String rejectionReason,
        int totalCapacity,
        int availableTickets,
        int ticketsSold,
        long confirmedBookings,
        BigDecimal revenue,
        List<InventoryAvailabilityResponse> inventories,
        Instant createdAt,
        Instant updatedAt
) {
}
