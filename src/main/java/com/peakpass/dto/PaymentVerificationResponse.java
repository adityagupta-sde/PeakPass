package com.peakpass.dto;

import com.peakpass.enums.PaymentStatus;

import java.math.BigDecimal;
import java.time.Instant;

public record PaymentVerificationResponse(
        Long paymentId,
        String paymentReference,
        String reservationId,
        String razorpayOrderId,
        String razorpayPaymentId,
        BigDecimal amount,
        String currency,
        PaymentStatus paymentStatus,
        boolean bookingConfirmed,
        boolean refundInitiated,
        String message,
        BookingResponse booking,
        Instant verifiedAt
) {
}
