package com.peakpass.dto;

import java.math.BigDecimal;

public record InventoryAvailabilityResponse(
        Long inventoryId,
        Long eventId,
        String eventName,
        Long ticketTypeId,
        String ticketTypeName,
        BigDecimal price,
        Integer totalQuantity,
        Integer availableQuantity,
        Integer soldQuantity,
        Integer heldQuantity,
        boolean inStock,
        Long version
) {
    public InventoryAvailabilityResponse(
            Long inventoryId,
            Long eventId,
            String eventName,
            Long ticketTypeId,
            String ticketTypeName,
            BigDecimal price,
            Integer totalQuantity,
            Integer availableQuantity,
            Integer soldQuantity,
            boolean inStock,
            Long version
    ) {
        this(
                inventoryId,
                eventId,
                eventName,
                ticketTypeId,
                ticketTypeName,
                price,
                totalQuantity,
                availableQuantity,
                soldQuantity,
                0,
                inStock,
                version
        );
    }
}
