package com.peakpass.dto;

import com.peakpass.enums.PaymentStatus;
import com.peakpass.enums.RefundStatus;

import java.math.BigDecimal;
import java.time.Instant;

public record AdminPaymentResponse(
        Long id,
        String paymentReference,
        String reservationId,
        Long userId,
        String userEmail,
        Long bookingId,
        String bookingReference,
        String razorpayOrderId,
        String razorpayPaymentId,
        BigDecimal amount,
        String currency,
        PaymentStatus status,
        RefundStatus refundStatus,
        String razorpayRefundId,
        String refundFailureReason,
        String failureReason,
        Instant verifiedAt,
        Instant capturedAt,
        Instant refundInitiatedAt,
        Instant refundedAt,
        Instant createdAt
) {
}
