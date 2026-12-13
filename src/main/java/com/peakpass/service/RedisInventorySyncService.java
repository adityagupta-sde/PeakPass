package com.peakpass.service;

import com.peakpass.dto.RedisAvailabilityResponse;
import com.peakpass.entity.EventInventory;
import com.peakpass.exception.ResourceNotFoundException;
import com.peakpass.repository.EventInventoryRepository;
import com.peakpass.repository.TicketReservationRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.context.event.ApplicationStartedEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

@Slf4j
@Service
@RequiredArgsConstructor
public class RedisInventorySyncService {

    private final EventInventoryRepository eventInventoryRepository;
    private final TicketReservationRepository ticketReservationRepository;
    private final RedisReservationGateway redisGateway;
    private final ReservationExpirationService reservationExpirationService;

    @EventListener(ApplicationStartedEvent.class)
    public void syncOnStartup() {
        try {
            reservationExpirationService.expireOverdueReservations();
            List<EventInventory> inventories = eventInventoryRepository.findAllWithDetails();
            for (EventInventory inventory : inventories) {
                initializeIfAbsent(inventory);
            }
            log.info("[V3] Startup Redis inventory sync checked {} inventory records without overwriting active holds",
                    inventories.size());
        } catch (Exception ex) {
            log.warn("[V3] Startup Redis inventory sync skipped (Redis may not be reachable yet): {}", ex.getMessage());
        }
    }

    @Transactional
    public RedisAvailabilityResponse initializeInventory(Long eventId, Long ticketTypeId, boolean forceReconcile) {
        if (forceReconcile) {
            try {
                reservationExpirationService.expireOverdueReservations();
            } catch (Exception ex) {
                log.warn("[V3] Pre-reconcile expiration sweep skipped: {}", ex.getMessage());
            }
        }
        EventInventory inventory = eventInventoryRepository
                .findWithDetailsByEventIdAndTicketTypeId(eventId, ticketTypeId)
                .orElseThrow(() -> new ResourceNotFoundException(
                        "Inventory not found for eventId=" + eventId + ", ticketTypeId=" + ticketTypeId));

        long activeHeld = ticketReservationRepository.sumActiveHeldQuantity(eventId, ticketTypeId, Instant.now());
        long targetAvailable = Math.max(0L, inventory.getAvailableQuantity() - activeHeld);

        String result = redisGateway.initializeInventory(eventId, ticketTypeId, targetAvailable, forceReconcile);
        log.info("[V3] Redis inventory init for eventId={}, ticketTypeId={}, forceReconcile={}, mysqlAvailable={}, activeHeld={}, target={}, result={}",
                eventId, ticketTypeId, forceReconcile, inventory.getAvailableQuantity(), activeHeld, targetAvailable, result);

        return buildAvailabilityResponse(inventory, activeHeld);
    }

    @Transactional(readOnly = true)
    public void initializeIfAbsent(EventInventory inventory) {
        Long eventId = inventory.getEvent().getId();
        Long ticketTypeId = inventory.getTicketType().getId();
        long activeHeld = ticketReservationRepository.sumActiveHeldQuantity(eventId, ticketTypeId, Instant.now());
        long targetAvailable = Math.max(0L, inventory.getAvailableQuantity() - activeHeld);
        redisGateway.initializeInventory(eventId, ticketTypeId, targetAvailable, false);
    }

    @Transactional(readOnly = true)
    public RedisAvailabilityResponse getAvailability(Long eventId, Long ticketTypeId) {
        EventInventory inventory = eventInventoryRepository
                .findWithDetailsByEventIdAndTicketTypeId(eventId, ticketTypeId)
                .orElseThrow(() -> new ResourceNotFoundException(
                        "Inventory not found for eventId=" + eventId + ", ticketTypeId=" + ticketTypeId));

        long activeHeld = ticketReservationRepository.sumActiveHeldQuantity(eventId, ticketTypeId, Instant.now());
        return buildAvailabilityResponse(inventory, activeHeld);
    }

    private RedisAvailabilityResponse buildAvailabilityResponse(EventInventory inventory, long activeHeld) {
        Long eventId = inventory.getEvent().getId();
        Long ticketTypeId = inventory.getTicketType().getId();
        Optional<Long> redisQty = redisGateway.getAvailableQuantity(eventId, ticketTypeId);
        long expectedRedis = Math.max(0L, inventory.getAvailableQuantity() - activeHeld);
        boolean initialized = redisQty.isPresent();
        boolean inSync = initialized && redisQty.get() == expectedRedis;

        return new RedisAvailabilityResponse(
                eventId,
                inventory.getEvent().getName(),
                ticketTypeId,
                inventory.getTicketType().getName(),
                inventory.getPrice(),
                inventory.getTotalQuantity(),
                inventory.getAvailableQuantity(),
                redisQty.orElse(null),
                activeHeld,
                initialized,
                inSync
        );
    }
}
