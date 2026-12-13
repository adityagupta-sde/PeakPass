package com.peakpass.dto;

import com.peakpass.enums.ReservationStatus;

import java.math.BigDecimal;
import java.time.Instant;

public record ReservationResponse(
        String reservationId,
        Long userId,
        Long eventId,
        Long ticketTypeId,
        Integer quantity,
        BigDecimal unitPrice,
        BigDecimal totalAmount,
        ReservationStatus status,
        Instant createdAt,
        Instant expiresAt,
        Long bookingId,
        String bookingReference
) {
}
