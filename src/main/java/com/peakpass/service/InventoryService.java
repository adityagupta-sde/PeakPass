package com.peakpass.service;

import com.peakpass.dto.AddInventoryRequest;
import com.peakpass.dto.InventoryAvailabilityResponse;
import com.peakpass.entity.Event;
import com.peakpass.entity.EventInventory;
import com.peakpass.entity.TicketType;
import com.peakpass.enums.EventStatus;
import com.peakpass.exception.InvalidBookingRequestException;
import com.peakpass.exception.ResourceNotFoundException;
import com.peakpass.repository.EventInventoryRepository;
import com.peakpass.repository.EventRepository;
import com.peakpass.repository.TicketReservationRepository;
import com.peakpass.repository.TicketTypeRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

@Slf4j
@Service
@RequiredArgsConstructor
public class InventoryService {

    static final int DEFAULT_CONCERT_CAPACITY = 50;

    private final EventInventoryRepository eventInventoryRepository;
    private final EventRepository eventRepository;
    private final TicketTypeRepository ticketTypeRepository;

    @Autowired(required = false)
    private RedisInventorySyncService redisInventorySyncService;

    @Autowired(required = false)
    private RedisReservationGateway redisGateway;

    @Autowired(required = false)
    private TicketReservationRepository ticketReservationRepository;

    @Transactional
    public InventoryAvailabilityResponse addInventory(AddInventoryRequest request) {
        if (request.quantity() != null && request.quantity() <= 0) {
            throw new InvalidBookingRequestException("Inventory quantity must be at least 1");
        }

        Event event = eventRepository.findById(request.eventId())
                .orElseThrow(() -> new ResourceNotFoundException("Event not found with id: " + request.eventId()));

        int quantityToAdd = resolveQuantity(request.quantity(), event);

        TicketType ticketType = ticketTypeRepository.findById(request.ticketTypeId())
                .orElseThrow(() -> new ResourceNotFoundException(
                        "Ticket type not found with id: " + request.ticketTypeId()));

        EventInventory inventory = eventInventoryRepository
                .findByEventIdAndTicketTypeId(request.eventId(), request.ticketTypeId())
                .map(existing -> {
                    existing.setPrice(request.price());
                    existing.setTotalQuantity(existing.getTotalQuantity() + quantityToAdd);
                    existing.setAvailableQuantity(existing.getAvailableQuantity() + quantityToAdd);
                    return existing;
                })
                .orElseGet(() -> EventInventory.builder()
                        .event(event)
                        .ticketType(ticketType)
                        .price(request.price())
                        .totalQuantity(quantityToAdd)
                        .availableQuantity(quantityToAdd)
                        .build());

        EventInventory saved = eventInventoryRepository.save(inventory);
        syncRedisSafely(event.getId(), ticketType.getId());
        return toAvailabilityResponse(saved);
    }

    public void syncRedisSafely(Long eventId, Long ticketTypeId) {
        if (redisInventorySyncService == null) {
            return;
        }
        try {
            redisInventorySyncService.initializeInventory(eventId, ticketTypeId, true);
        } catch (Exception ex) {
            log.warn("Could not immediately sync Redis inventory for eventId={}, ticketTypeId={}: {}",
                    eventId, ticketTypeId, ex.getMessage());
        }
    }

    static boolean isConcertEvent(Event event) {
        if (event == null) {
            return false;
        }
        String name = event.getName() != null ? event.getName().toLowerCase() : "";
        String category = event.getCategory() != null ? event.getCategory().toLowerCase() : "";
        return name.contains("concert") || category.contains("concert");
    }

    private int resolveQuantity(Integer requestedQuantity, Event event) {
        if (requestedQuantity != null) {
            return requestedQuantity;
        }
        if (isConcertEvent(event)) {
            return DEFAULT_CONCERT_CAPACITY;
        }
        throw new InvalidBookingRequestException("Inventory quantity must be at least 1");
    }

    @Transactional(readOnly = true)
    public InventoryAvailabilityResponse getAvailability(Long eventId, Long ticketTypeId) {
        EventInventory inventory = eventInventoryRepository
                .findWithDetailsByEventIdAndTicketTypeId(eventId, ticketTypeId)
                .orElseThrow(() -> new ResourceNotFoundException(
                        "Inventory not found for eventId=" + eventId + ", ticketTypeId=" + ticketTypeId));

        return toLiveAvailabilityResponse(inventory, Instant.now());
    }

    @Transactional(readOnly = true)
    public List<InventoryAvailabilityResponse> getAvailabilityForEvent(Long eventId) {
        Event event = eventRepository.findById(eventId)
                .orElseThrow(() -> new ResourceNotFoundException("Event not found with id: " + eventId));
        if (event.getStatus() != EventStatus.ACTIVE) {
            throw new ResourceNotFoundException("Event not found with id: " + eventId);
        }

        Instant now = Instant.now();
        return eventInventoryRepository.findAllByEventIdWithDetails(eventId).stream()
                .filter(inv -> inv.getTicketType().isActive())
                .map(inv -> toLiveAvailabilityResponse(inv, now))
                .toList();
    }

    public InventoryAvailabilityResponse toAvailabilityResponse(EventInventory inventory) {
        int mysqlAvail = Math.max(0, Math.min(inventory.getTotalQuantity(), inventory.getAvailableQuantity()));
        return buildAvailabilityResponse(inventory, mysqlAvail, 0);
    }

    private InventoryAvailabilityResponse toLiveAvailabilityResponse(EventInventory inventory, Instant now) {
        int total = Math.max(0, inventory.getTotalQuantity());
        int mysqlAvail = Math.max(0, Math.min(total, inventory.getAvailableQuantity()));
        int activeHeld = resolveActiveHeldQuantity(inventory, mysqlAvail, now);
        int availableNow = resolveLiveAvailableQuantity(inventory, mysqlAvail, activeHeld);
        return buildAvailabilityResponse(inventory, availableNow, activeHeld);
    }

    private InventoryAvailabilityResponse buildAvailabilityResponse(
            EventInventory inventory,
            int availableNow,
            int heldQuantity) {
        int total = Math.max(0, inventory.getTotalQuantity());
        int mysqlAvail = Math.max(0, Math.min(total, inventory.getAvailableQuantity()));
        int confirmedSold = Math.max(0, total - mysqlAvail);
        int safeAvailable = Math.max(0, availableNow);
        int safeHeld = Math.max(0, Math.min(mysqlAvail, heldQuantity));
        return new InventoryAvailabilityResponse(
                inventory.getId(),
                inventory.getEvent().getId(),
                inventory.getEvent().getName(),
                inventory.getTicketType().getId(),
                inventory.getTicketType().getName(),
                inventory.getPrice(),
                total,
                safeAvailable,
                confirmedSold,
                safeHeld,
                inventory.getTicketType().isActive() && safeAvailable > 0,
                inventory.getVersion()
        );
    }

    private int resolveActiveHeldQuantity(EventInventory inventory, int mysqlAvail, Instant now) {
        if (ticketReservationRepository == null) {
            return 0;
        }
        try {
            long held = ticketReservationRepository.sumActiveHeldQuantity(
                    inventory.getEvent().getId(), inventory.getTicketType().getId(), now);
            return (int) Math.max(0L, Math.min(mysqlAvail, held));
        } catch (Exception ignored) {
            return 0;
        }
    }

    private int resolveLiveAvailableQuantity(EventInventory inventory, Instant now) {
        int total = Math.max(0, inventory.getTotalQuantity());
        int mysqlAvail = Math.max(0, Math.min(total, inventory.getAvailableQuantity()));
        int activeHeld = resolveActiveHeldQuantity(inventory, mysqlAvail, now);
        return resolveLiveAvailableQuantity(inventory, mysqlAvail, activeHeld);
    }

    private int resolveLiveAvailableQuantity(EventInventory inventory, int mysqlAvail, int activeHeld) {
        int mysqlEffectiveAvail = Math.max(0, mysqlAvail - activeHeld);
        if (redisGateway != null) {
            try {
                Optional<Long> redisQty = redisGateway.getAvailableQuantity(
                        inventory.getEvent().getId(), inventory.getTicketType().getId());
                if (redisQty.isPresent()) {
                    return (int) Math.max(0L, Math.min(redisQty.get(), mysqlEffectiveAvail));
                }
            } catch (Exception ex) {
                log.debug("Falling back to MySQL availability for eventId={}: {}",
                        inventory.getEvent().getId(), ex.getMessage());
            }
        }
        return mysqlEffectiveAvail;
    }
}
