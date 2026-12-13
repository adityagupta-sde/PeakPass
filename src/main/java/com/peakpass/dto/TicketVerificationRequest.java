package com.peakpass.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record TicketVerificationRequest(
        @NotBlank(message = "Ticket QR token or entry code is required")
        @Size(max = 128, message = "Ticket QR token or entry code is invalid")
        String token
) {
}
