package com.peakpass.dto;

import java.time.Instant;
import java.time.LocalDateTime;

public record TicketVerificationResponse(
        boolean valid,
        String verificationStatus,
        String message,
        String bookingReference,
        String eventName,
        String venue,
        LocalDateTime eventDate,
        String ticketTypeName,
        Integer quantity,
        String entryCode,
        boolean entryUsed,
        Instant entryUsedAt
) {
}
