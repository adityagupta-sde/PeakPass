package com.peakpass.dto;

import java.math.BigDecimal;

public record AdminOverviewResponse(
        long totalUsers,
        long totalStandardUsers,
        long totalHosts,
        long pendingHostApplications,
        long totalEvents,
        long publishedEvents,
        long pendingEventApprovals,
        long totalBookings,
        long confirmedBookings,
        long totalTicketsSold,
        long totalTicketsAvailable,
        long successfulPayments,
        BigDecimal grossTicketSales,
        BigDecimal totalRevenue
) {
}
