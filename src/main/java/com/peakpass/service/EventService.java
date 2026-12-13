package com.peakpass.service;

import com.peakpass.dto.CreateEventRequest;
import com.peakpass.dto.EventDetailsResponse;
import com.peakpass.dto.EventResponse;
import com.peakpass.dto.InventoryAvailabilityResponse;
import com.peakpass.entity.Event;
import com.peakpass.entity.EventInventory;
import com.peakpass.entity.TicketType;
import com.peakpass.enums.EventStatus;
import com.peakpass.enums.UserRole;
import com.peakpass.exception.DuplicateResourceException;
import com.peakpass.exception.ResourceNotFoundException;
import com.peakpass.repository.EventInventoryRepository;
import com.peakpass.repository.EventRepository;
import com.peakpass.repository.TicketReservationRepository;
import com.peakpass.repository.TicketTypeRepository;
import com.peakpass.security.PeakPassUserPrincipal;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

@Slf4j
@Service
@RequiredArgsConstructor
public class EventService {

    private static final String DEFAULT_CONCERT_TICKET_TYPE = "General Admission";
    private static final BigDecimal DEFAULT_CONCERT_PRICE = new BigDecimal("499.00");

    private final EventRepository eventRepository;
    private final EventInventoryRepository eventInventoryRepository;
    private final TicketTypeRepository ticketTypeRepository;
    private final InventoryService inventoryService;

    @Autowired(required = false)
    private RedisReservationGateway redisGateway;

    @Autowired(required = false)
    private TicketReservationRepository ticketReservationRepository;

    @Transactional
    public EventResponse createEvent(CreateEventRequest request) {
        String normalizedName = request.name().trim();
        String normalizedVenue = request.venue().trim();

        if (eventRepository.existsByNameIgnoreCaseAndVenueIgnoreCaseAndEventDate(
                normalizedName, normalizedVenue, request.eventDate())) {
            throw new DuplicateResourceException(
                    "Event already exists with the same name, venue, and date");
        }

        Event event = Event.builder()
                .name(normalizedName)
                .description(request.description() != null ? request.description().trim() : null)
                .venue(normalizedVenue)
                .city(request.city() != null && !request.city().isBlank() ? request.city().trim() : null)
                .eventDate(request.eventDate())
                .status(EventStatus.ACTIVE)
                .category(request.category() != null && !request.category().isBlank()
                        ? request.category().trim() : "Live Event")
                .bannerUrl(request.bannerUrl() != null && !request.bannerUrl().isBlank()
                        ? request.bannerUrl().trim() : null)
                .featured(Boolean.TRUE.equals(request.featured()))
                .build();

        Event saved = eventRepository.save(event);
        EventInventory seeded = seedDefaultConcertInventory(saved);
        BigDecimal startingPrice = seeded != null ? seeded.getPrice() : null;
        int totalCap = seeded != null ? seeded.getTotalQuantity() : 0;
        int availCap = seeded != null ? seeded.getAvailableQuantity() : 0;
        if (seeded != null) {
            inventoryService.syncRedisSafely(saved.getId(), seeded.getTicketType().getId());
        }
        return toEventResponse(saved, startingPrice, totalCap, availCap, LocalDateTime.now());
    }

    private EventInventory seedDefaultConcertInventory(Event event) {
        if (!InventoryService.isConcertEvent(event)) {
            return null;
        }
        TicketType defaultType = ticketTypeRepository.findByNameIgnoreCase(DEFAULT_CONCERT_TICKET_TYPE)
                .orElse(null);
        if (defaultType == null) {
            return null;
        }
        if (eventInventoryRepository.findByEventIdAndTicketTypeId(event.getId(), defaultType.getId()).isPresent()) {
            return null;
        }
        EventInventory inventory = EventInventory.builder()
                .event(event)
                .ticketType(defaultType)
                .price(DEFAULT_CONCERT_PRICE)
                .totalQuantity(InventoryService.DEFAULT_CONCERT_CAPACITY)
                .availableQuantity(InventoryService.DEFAULT_CONCERT_CAPACITY)
                .build();
        return eventInventoryRepository.save(inventory);
    }

    @Transactional(readOnly = true)
    public List<EventResponse> getAllEvents() {
        return getAllEvents(null, null);
    }

    @Transactional(readOnly = true)
    public List<EventResponse> getAllEvents(String search, String category) {
        Map<Long, BigDecimal> startingPrices = new HashMap<>();
        Map<Long, Integer> totalCapacities = new HashMap<>();
        Map<Long, Integer> availableCounts = new HashMap<>();
        Instant instantNow = Instant.now();
        LocalDateTime now = LocalDateTime.now();

        for (EventInventory inv : eventInventoryRepository.findAllWithDetails()) {
            if (!inv.getTicketType().isActive()) {
                continue;
            }
            Long eventId = inv.getEvent().getId();
            int liveAvailable = resolveLiveAvailableQuantity(inv, instantNow);
            startingPrices.merge(eventId, inv.getPrice(), BigDecimal::min);
            totalCapacities.merge(eventId, inv.getTotalQuantity(), Integer::sum);
            availableCounts.merge(eventId, liveAvailable, Integer::sum);
        }

        String normalizedSearch = search != null && !search.isBlank() ? search.trim().toLowerCase() : null;
        String normalizedCategory = category != null && !category.isBlank() ? category.trim().toLowerCase() : null;

        return eventRepository.findByStatusOrderByEventDateAsc(EventStatus.ACTIVE).stream()
                .filter(e -> matchesSearch(e, normalizedSearch))
                .filter(e -> matchesCategory(e, normalizedCategory))
                .map(e -> toEventResponse(
                        e,
                        startingPrices.get(e.getId()),
                        totalCapacities.getOrDefault(e.getId(), 0),
                        availableCounts.getOrDefault(e.getId(), 0),
                        now))
                .toList();
    }

    @Transactional(readOnly = true)
    public EventDetailsResponse getEventDetails(Long eventId) {
        return getEventDetails(eventId, null);
    }

    @Transactional(readOnly = true)
    public EventDetailsResponse getEventDetails(Long eventId, PeakPassUserPrincipal principal) {
        Event event = eventRepository.findWithHostById(eventId)
                .orElseThrow(() -> new ResourceNotFoundException("Event not found with id: " + eventId));

        if (event.getStatus() != EventStatus.ACTIVE && !canViewUnpublished(event, principal)) {
            throw new ResourceNotFoundException("Event not found with id: " + eventId);
        }

        Instant instantNow = Instant.now();
        LocalDateTime now = LocalDateTime.now();

        List<InventoryAvailabilityResponse> inventories = eventInventoryRepository
                .findAllByEventIdWithDetails(eventId)
                .stream()
                .filter(inv -> inv.getTicketType().isActive() || canViewUnpublished(event, principal))
                .map(inv -> toLiveAvailabilityResponse(inv, instantNow))
                .toList();

        int totalCapacity = inventories.stream().mapToInt(InventoryAvailabilityResponse::totalQuantity).sum();
        int availableTickets = inventories.stream()
                .filter(InventoryAvailabilityResponse::inStock)
                .mapToInt(InventoryAvailabilityResponse::availableQuantity)
                .sum();

        BookingSupport.BookingDisplayInfo display =
                BookingSupport.evaluateBookingDisplay(event, totalCapacity, availableTickets, now);

        return new EventDetailsResponse(
                event.getId(),
                event.getName(),
                event.getDescription(),
                event.getVenue(),
                event.getCity(),
                event.getEventDate(),
                display.bookingOpensAt(),
                event.getStatus(),
                event.getCategory(),
                event.getBannerUrl(),
                event.isFeatured(),
                event.getHost() != null ? event.getHost().getFullName() : null,
                canViewUnpublished(event, principal) ? event.getRejectionReason() : null,
                totalCapacity,
                availableTickets,
                display.bookable(),
                display.bookingState(),
                display.primaryTag(),
                display.urgencyTag(),
                inventories,
                event.getCreatedAt(),
                event.getUpdatedAt()
        );
    }

    private InventoryAvailabilityResponse toLiveAvailabilityResponse(EventInventory inv, Instant now) {
        int total = Math.max(0, inv.getTotalQuantity());
        int mysqlAvail = Math.max(0, Math.min(total, inv.getAvailableQuantity()));
        int confirmedSold = Math.max(0, total - mysqlAvail);
        int activeHeld = resolveActiveHeldQuantity(inv, mysqlAvail, now);
        int liveAvailable = resolveLiveAvailableQuantity(inv, mysqlAvail, activeHeld);
        return new InventoryAvailabilityResponse(
                inv.getId(),
                inv.getEvent().getId(),
                inv.getEvent().getName(),
                inv.getTicketType().getId(),
                inv.getTicketType().getName(),
                inv.getPrice(),
                total,
                liveAvailable,
                confirmedSold,
                activeHeld,
                inv.getTicketType().isActive() && liveAvailable > 0,
                inv.getVersion()
        );
    }

    private int resolveActiveHeldQuantity(EventInventory inv, int mysqlAvail, Instant now) {
        if (ticketReservationRepository == null) {
            return 0;
        }
        try {
            long held = ticketReservationRepository.sumActiveHeldQuantity(
                    inv.getEvent().getId(), inv.getTicketType().getId(), now);
            return (int) Math.max(0L, Math.min(mysqlAvail, held));
        } catch (Exception ignored) {
            return 0;
        }
    }

    private int resolveLiveAvailableQuantity(EventInventory inv, Instant now) {
        int total = Math.max(0, inv.getTotalQuantity());
        int mysqlAvail = Math.max(0, Math.min(total, inv.getAvailableQuantity()));
        int activeHeld = resolveActiveHeldQuantity(inv, mysqlAvail, now);
        return resolveLiveAvailableQuantity(inv, mysqlAvail, activeHeld);
    }

    private int resolveLiveAvailableQuantity(EventInventory inv, int mysqlAvail, int activeHeld) {
        int mysqlEffectiveAvail = Math.max(0, mysqlAvail - activeHeld);
        if (redisGateway != null) {
            try {
                Optional<Long> redisQty = redisGateway.getAvailableQuantity(
                        inv.getEvent().getId(), inv.getTicketType().getId());
                if (redisQty.isPresent()) {
                    return (int) Math.max(0L, Math.min(redisQty.get(), mysqlEffectiveAvail));
                }
            } catch (Exception ex) {
                log.debug("Falling back to MySQL availability for eventId={}: {}",
                        inv.getEvent().getId(), ex.getMessage());
            }
        }
        return mysqlEffectiveAvail;
    }

    private boolean canViewUnpublished(Event event, PeakPassUserPrincipal principal) {
        if (principal == null) {
            return false;
        }
        if (principal.role() == UserRole.ADMIN) {
            return true;
        }
        return principal.role() == UserRole.HOST
                && event.getHost() != null
                && event.getHost().getId().equals(principal.userId());
    }

    private boolean matchesSearch(Event event, String normalizedSearch) {
        if (normalizedSearch == null) {
            return true;
        }
        return event.getName().toLowerCase().contains(normalizedSearch)
                || event.getVenue().toLowerCase().contains(normalizedSearch)
                || (event.getCity() != null && event.getCity().toLowerCase().contains(normalizedSearch))
                || (event.getDescription() != null && event.getDescription().toLowerCase().contains(normalizedSearch));
    }

    private boolean matchesCategory(Event event, String normalizedCategory) {
        if (normalizedCategory == null) {
            return true;
        }
        return event.getCategory() != null && event.getCategory().toLowerCase().equals(normalizedCategory);
    }

    private EventResponse toEventResponse(
            Event event,
            BigDecimal startingPrice,
            int totalCapacity,
            int availableTickets,
            LocalDateTime now) {
        BookingSupport.BookingDisplayInfo display =
                BookingSupport.evaluateBookingDisplay(event, totalCapacity, availableTickets, now);
        return new EventResponse(
                event.getId(),
                event.getName(),
                event.getDescription(),
                event.getVenue(),
                event.getCity(),
                event.getEventDate(),
                display.bookingOpensAt(),
                event.getStatus(),
                event.getCategory(),
                event.getBannerUrl(),
                event.isFeatured(),
                event.getHost() != null ? event.getHost().getFullName() : null,
                startingPrice,
                totalCapacity,
                availableTickets,
                display.bookable(),
                display.bookingState(),
                display.primaryTag(),
                display.urgencyTag(),
                event.getCreatedAt(),
                event.getUpdatedAt()
        );
    }
}
