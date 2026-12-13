package com.peakpass.dto;

import java.math.BigDecimal;

public record RedisAvailabilityResponse(
        Long eventId,
        String eventName,
        Long ticketTypeId,
        String ticketTypeName,
        BigDecimal price,
        Integer mysqlTotalQuantity,
        Integer mysqlAvailableQuantity,
        Long redisAvailableQuantity,
        Long activeHeldQuantity,
        boolean initializedInRedis,
        boolean inSync
) {
}
