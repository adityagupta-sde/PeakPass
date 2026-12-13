package com.peakpass.dto;

public record WebhookAckResponse(
        boolean accepted,
        boolean duplicate,
        String eventId,
        String eventType,
        String message
) {
}
