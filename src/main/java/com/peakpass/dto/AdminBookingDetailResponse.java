package com.peakpass.dto;

import com.peakpass.enums.BookingStatus;
import com.peakpass.enums.PaymentStatus;
import com.peakpass.enums.RefundStatus;
import com.peakpass.enums.ReservationStatus;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDateTime;

public record AdminBookingDetailResponse(
        Long id,
        String bookingReference,
        String reservationId,
        ReservationStatus reservationStatus,
        Long userId,
        String userFullName,
        String userEmail,
        Long eventId,
        String eventName,
        String venue,
        LocalDateTime eventDate,
        Long ticketTypeId,
        String ticketTypeName,
        Integer quantity,
        BigDecimal unitPrice,
        BigDecimal totalAmount,
        BookingStatus status,
        PaymentStatus paymentStatus,
        String paymentReference,
        String razorpayPaymentId,
        RefundStatus refundStatus,
        String razorpayRefundId,
        Instant refundedAt,
        Instant cancelledAt,
        Instant createdAt
) {
}
