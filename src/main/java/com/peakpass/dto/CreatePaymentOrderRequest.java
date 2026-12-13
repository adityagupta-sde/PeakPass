package com.peakpass.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

public record CreatePaymentOrderRequest(
        @NotBlank(message = "Reservation ID is required")
        String reservationId,

        @NotNull(message = "User ID is required")
        Long userId
) {
}
