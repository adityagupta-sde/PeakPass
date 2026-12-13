package com.peakpass.dto;

import com.peakpass.enums.PaymentStatus;

import java.math.BigDecimal;
import java.time.Instant;

public record PaymentOrderResponse(
        Long paymentId,
        String paymentReference,
        String reservationId,
        String razorpayOrderId,
        String razorpayKeyId,
        BigDecimal amount,
        String currency,
        PaymentStatus status,
        Instant expiresAt,
        Instant createdAt
) {
}
