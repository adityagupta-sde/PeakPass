package com.peakpass.dto;

import com.peakpass.enums.EventStatus;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDateTime;

public record EventResponse(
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
        BigDecimal startingPrice,
        Integer totalCapacity,
        Integer availableTickets,
        boolean bookable,
        String bookingState,
        String primaryTag,
        String urgencyTag,
        Instant createdAt,
        Instant updatedAt
) {
}
