package com.peakpass.dto;

import jakarta.validation.constraints.NotNull;

public record ReservationActionRequest(
        @NotNull(message = "User ID is required")
        Long userId
) {
}
