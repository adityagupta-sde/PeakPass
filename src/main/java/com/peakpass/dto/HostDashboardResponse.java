package com.peakpass.dto;

import java.math.BigDecimal;
import java.util.List;

public record HostDashboardResponse(
        long totalEvents,
        long publishedEvents,
        long pendingEvents,
        long draftEvents,
        int totalTicketsSold,
        long totalConfirmedBookings,
        BigDecimal totalRevenue,
        List<HostEventSummaryResponse> events
) {
}
