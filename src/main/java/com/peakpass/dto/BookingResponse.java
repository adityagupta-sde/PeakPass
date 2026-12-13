package com.peakpass.dto;

import com.peakpass.enums.BookingStatus;
import com.peakpass.enums.RefundStatus;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDateTime;

public record BookingResponse(
        Long id,
        String bookingReference,
        Long userId,
        String userFullName,
        String userEmail,
        Long eventId,
        String eventName,
        String venue,
        String eventCity,
        String eventBannerUrl,
        LocalDateTime eventDate,
        Long ticketTypeId,
        String ticketTypeName,
        Integer quantity,
        BigDecimal unitPrice,
        BigDecimal totalAmount,
        BookingStatus status,
        String ticketVerificationToken,
        String entryCode,
        boolean entryUsed,
        Instant entryUsedAt,
        Instant cancelledAt,
        RefundStatus refundStatus,
        String razorpayRefundId,
        Instant refundInitiatedAt,
        Instant refundedAt,
        String refundMessage,
        Instant createdAt
) {
}
