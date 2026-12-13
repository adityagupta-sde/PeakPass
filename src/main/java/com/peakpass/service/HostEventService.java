package com.peakpass.service;

import com.peakpass.dto.AdminBookingDetailResponse;
import com.peakpass.dto.HostDashboardResponse;
import com.peakpass.dto.HostEventSummaryResponse;
import com.peakpass.dto.HostTicketTierInput;
import com.peakpass.dto.InventoryAvailabilityResponse;
import com.peakpass.dto.UpsertHostEventRequest;
import com.peakpass.dto.UpsertHostTicketTierRequest;
import com.peakpass.entity.Booking;
import com.peakpass.entity.Event;
import com.peakpass.entity.EventInventory;
import com.peakpass.entity.Payment;
import com.peakpass.entity.TicketReservation;
import com.peakpass.entity.TicketType;
import com.peakpass.entity.User;
import com.peakpass.enums.BookingStatus;
import com.peakpass.enums.EventStatus;
import com.peakpass.enums.PaymentStatus;
import com.peakpass.enums.UserRole;
import com.peakpass.exception.DuplicateResourceException;
import com.peakpass.exception.InvalidBookingRequestException;
import com.peakpass.exception.ResourceNotFoundException;
import com.peakpass.exception.UnauthorizedReservationAccessException;
import com.peakpass.repository.BookingRepository;
import com.peakpass.repository.EventInventoryRepository;
import com.peakpass.repository.EventRepository;
import com.peakpass.repository.PaymentRepository;
import com.peakpass.repository.TicketReservationRepository;
import com.peakpass.repository.TicketTypeRepository;
import com.peakpass.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

@Service
@RequiredArgsConstructor
public class HostEventService {

    private final EventRepository eventRepository;
    private final EventInventoryRepository eventInventoryRepository;
    private final TicketTypeRepository ticketTypeRepository;
    private final BookingRepository bookingRepository;
    private final PaymentRepository paymentRepository;
    private final TicketReservationRepository ticketReservationRepository;
    private final UserRepository userRepository;
    private final InventoryService inventoryService;

    @Transactional(readOnly = true)
    public HostDashboardResponse getDashboard(Long hostUserId) {
        User host = requireActiveHostOrAdmin(hostUserId);
        List<Event> events = eventRepository.findAllByHostIdWithHostOrderByCreatedAtDesc(host.getId());
        List<Booking> hostBookings = bookingRepository.findHistoryByHostId(host.getId());

        Map<Long, List<Booking>> bookingsByEvent = new HashMap<>();
        for (Booking b : hostBookings) {
            bookingsByEvent.computeIfAbsent(b.getEvent().getId(), k -> new java.util.ArrayList<>()).add(b);
        }
        Map<Long, Payment> paymentsByBookingId = loadPaymentsByBookingId(hostBookings);

        List<HostEventSummaryResponse> eventSummaries = events.stream()
                .map(ev -> toHostEventSummary(
                        ev,
                        bookingsByEvent.getOrDefault(ev.getId(), List.of()),
                        paymentsByBookingId))
                .toList();

        long published = eventSummaries.stream().filter(e -> e.status() == EventStatus.ACTIVE).count();
        long pending = eventSummaries.stream().filter(e -> e.status() == EventStatus.PENDING_APPROVAL).count();
        long draft = eventSummaries.stream().filter(e -> e.status() == EventStatus.DRAFT).count();
        int totalTicketsSold = eventSummaries.stream().mapToInt(HostEventSummaryResponse::ticketsSold).sum();
        long totalConfirmedBookings = eventSummaries.stream().mapToLong(HostEventSummaryResponse::confirmedBookings).sum();
        BigDecimal totalRevenue = eventSummaries.stream()
                .map(HostEventSummaryResponse::revenue)
                .reduce(BigDecimal.ZERO, BigDecimal::add);

        return new HostDashboardResponse(
                eventSummaries.size(),
                published,
                pending,
                draft,
                totalTicketsSold,
                totalConfirmedBookings,
                totalRevenue,
                eventSummaries
        );
    }

    @Transactional(readOnly = true)
    public HostEventSummaryResponse getOwnedEvent(Long hostUserId, Long eventId) {
        requireActiveHostOrAdmin(hostUserId);
        Event event = requireOwnedEvent(hostUserId, eventId);
        List<Booking> eventBookings = bookingRepository.findHistoryByEventId(event.getId());
        return toHostEventSummary(event, eventBookings, loadPaymentsByBookingId(eventBookings));
    }

    @Transactional
    public HostEventSummaryResponse createEvent(Long hostUserId, UpsertHostEventRequest request) {
        User host = requireActiveVerifiedHostOrAdmin(hostUserId);
        String normalizedName = request.name().trim();
        String normalizedVenue = request.venue().trim();

        if (eventRepository.existsByNameIgnoreCaseAndVenueIgnoreCaseAndEventDate(
                normalizedName, normalizedVenue, request.eventDate())) {
            throw new DuplicateResourceException("An event already exists with the same name, venue, and date");
        }

        boolean submit = Boolean.TRUE.equals(request.submitForApproval());
        List<HostTicketTierInput> tiers = request.ticketTiers() != null ? request.ticketTiers() : List.of();
        if (submit && tiers.isEmpty()) {
            throw new InvalidBookingRequestException("Add at least one ticket tier before submitting for approval");
        }

        Event event = Event.builder()
                .name(normalizedName)
                .description(trimToNull(request.description()))
                .venue(normalizedVenue)
                .city(request.city().trim())
                .eventDate(request.eventDate())
                .bookingOpensAt(request.bookingOpensAt())
                .status(submit ? EventStatus.PENDING_APPROVAL : EventStatus.DRAFT)
                .category(request.category().trim())
                .bannerUrl(trimToNull(request.bannerUrl()))
                .featured(false)
                .host(host)
                .build();

        Event saved = eventRepository.save(event);

        for (HostTicketTierInput tier : tiers) {
            upsertTierOnEvent(saved, tier.ticketTypeId(), tier.ticketTypeName(), tier.description(), tier.price(), tier.quantity());
        }

        return toHostEventSummary(saved, List.of(), Map.of());
    }

    @Transactional
    public HostEventSummaryResponse updateEvent(Long hostUserId, Long eventId, UpsertHostEventRequest request) {
        requireActiveVerifiedHostOrAdmin(hostUserId);
        Event event = requireOwnedEvent(hostUserId, eventId);

        if (event.getStatus() == EventStatus.CANCELLED || event.getStatus() == EventStatus.COMPLETED) {
            throw new InvalidBookingRequestException(
                    "Cannot edit an event in status: " + event.getStatus());
        }

        event.setName(request.name().trim());
        event.setDescription(trimToNull(request.description()));
        event.setVenue(request.venue().trim());
        event.setCity(request.city().trim());
        event.setEventDate(request.eventDate());
        event.setBookingOpensAt(request.bookingOpensAt());
        event.setCategory(request.category().trim());
        event.setBannerUrl(trimToNull(request.bannerUrl()));
        event.setRejectionReason(null);

        if (request.ticketTiers() != null && !request.ticketTiers().isEmpty()) {
            for (HostTicketTierInput tier : request.ticketTiers()) {
                updateOrCreateTierDuringEventEdit(event, tier);
            }
        }

        if (event.getStatus() != EventStatus.ACTIVE) {
            if (Boolean.TRUE.equals(request.submitForApproval())) {
                List<EventInventory> existingTiers = eventInventoryRepository.findAllByEventIdWithDetails(eventId);
                if (existingTiers.isEmpty()) {
                    throw new InvalidBookingRequestException("Add at least one ticket tier before submitting for approval");
                }
                event.setStatus(EventStatus.PENDING_APPROVAL);
            } else if (event.getStatus() != EventStatus.PENDING_APPROVAL) {
                event.setStatus(EventStatus.DRAFT);
            }
        }

        Event saved = eventRepository.save(event);
        if (saved.getStatus() == EventStatus.ACTIVE) {
            for (EventInventory inv : eventInventoryRepository.findAllByEventIdWithDetails(eventId)) {
                inventoryService.syncRedisSafely(saved.getId(), inv.getTicketType().getId());
            }
        }

        List<Booking> eventBookings = bookingRepository.findHistoryByEventId(eventId);
        return toHostEventSummary(saved, eventBookings, loadPaymentsByBookingId(eventBookings));
    }

    @Transactional
    public HostEventSummaryResponse submitForApproval(Long hostUserId, Long eventId) {
        requireActiveVerifiedHostOrAdmin(hostUserId);
        Event event = requireOwnedEvent(hostUserId, eventId);

        if (event.getStatus() != EventStatus.DRAFT
                && event.getStatus() != EventStatus.REJECTED
                && event.getStatus() != EventStatus.UNPUBLISHED) {
            throw new InvalidBookingRequestException(
                    "Event cannot be submitted for approval from status: " + event.getStatus());
        }
        if (!event.getEventDate().isAfter(LocalDateTime.now())) {
            throw new InvalidBookingRequestException("Event date must be in the future before submission");
        }

        List<EventInventory> inventories = eventInventoryRepository.findAllByEventIdWithDetails(eventId);
        int totalCap = inventories.stream().mapToInt(EventInventory::getTotalQuantity).sum();
        if (inventories.isEmpty() || totalCap < 1) {
            throw new InvalidBookingRequestException("Add at least one ticket tier with capacity before submitting");
        }

        event.setStatus(EventStatus.PENDING_APPROVAL);
        event.setRejectionReason(null);
        Event saved = eventRepository.save(event);
        List<Booking> eventBookings = bookingRepository.findHistoryByEventId(eventId);
        return toHostEventSummary(saved, eventBookings, loadPaymentsByBookingId(eventBookings));
    }

    @Transactional
    public InventoryAvailabilityResponse upsertTicketTier(
            Long hostUserId,
            Long eventId,
            UpsertHostTicketTierRequest request) {
        requireActiveVerifiedHostOrAdmin(hostUserId);
        Event event = requireOwnedEvent(hostUserId, eventId);

        if (event.getStatus() == EventStatus.CANCELLED || event.getStatus() == EventStatus.COMPLETED) {
            throw new InvalidBookingRequestException("Cannot modify ticket tiers for a " + event.getStatus() + " event");
        }

        EventInventory saved = upsertTierOnEvent(
                event,
                request.ticketTypeId(),
                request.ticketTypeName(),
                request.description(),
                request.price(),
                request.quantity()
        );

        if (event.getStatus() == EventStatus.ACTIVE) {
            inventoryService.syncRedisSafely(event.getId(), saved.getTicketType().getId());
        }
        return inventoryService.toAvailabilityResponse(saved);
    }

    @Transactional
    public HostEventSummaryResponse cancelEvent(Long hostUserId, Long eventId) {
        requireActiveHostOrAdmin(hostUserId);
        Event event = requireOwnedEvent(hostUserId, eventId);

        if (event.getStatus() == EventStatus.COMPLETED) {
            throw new InvalidBookingRequestException("Completed events cannot be cancelled");
        }

        event.setStatus(EventStatus.CANCELLED);
        Event saved = eventRepository.save(event);
        List<Booking> eventBookings = bookingRepository.findHistoryByEventId(eventId);
        return toHostEventSummary(saved, eventBookings, loadPaymentsByBookingId(eventBookings));
    }

    @Transactional(readOnly = true)
    public List<AdminBookingDetailResponse> getBookingsForHost(Long hostUserId, Long eventId) {
        requireActiveHostOrAdmin(hostUserId);
        List<Booking> bookings;
        if (eventId != null) {
            requireOwnedEvent(hostUserId, eventId);
            bookings = bookingRepository.findHistoryByEventId(eventId);
        } else {
            bookings = bookingRepository.findHistoryByHostId(hostUserId);
        }

        if (bookings.isEmpty()) {
            return List.of();
        }

        List<Long> bookingIds = bookings.stream().map(Booking::getId).toList();
        Map<Long, Payment> paymentsByBookingId = new HashMap<>();
        for (Payment p : paymentRepository.findByBookingIdIn(bookingIds)) {
            if (p.getBooking() != null) {
                paymentsByBookingId.put(p.getBooking().getId(), p);
            }
        }

        Map<String, TicketReservation> reservationsById = new HashMap<>();
        for (Booking b : bookings) {
            if (b.getReservationId() != null) {
                ticketReservationRepository.findWithDetailsByReservationId(b.getReservationId())
                        .ifPresent(r -> reservationsById.put(b.getReservationId(), r));
            }
        }

        return bookings.stream()
                .map(b -> {
                    Payment pay = paymentsByBookingId.get(b.getId());
                    TicketReservation res = b.getReservationId() != null
                            ? reservationsById.get(b.getReservationId())
                            : null;
                    return new AdminBookingDetailResponse(
                            b.getId(),
                            b.getBookingReference(),
                            b.getReservationId(),
                            res != null ? res.getStatus() : null,
                            b.getUser().getId(),
                            b.getUser().getFullName(),
                            b.getUser().getEmail(),
                            b.getEvent().getId(),
                            b.getEvent().getName(),
                            b.getEvent().getVenue(),
                            b.getEvent().getEventDate(),
                            b.getTicketType().getId(),
                            b.getTicketType().getName(),
                            b.getQuantity(),
                            b.getUnitPrice(),
                            b.getTotalAmount(),
                            b.getStatus(),
                            pay != null ? pay.getStatus() : null,
                            pay != null ? pay.getPaymentReference() : null,
                            pay != null ? pay.getRazorpayPaymentId() : null,
                            pay != null ? pay.getRefundStatus() : null,
                            pay != null ? pay.getRazorpayRefundId() : null,
                            pay != null ? pay.getRefundedAt() : null,
                            b.getCancelledAt(),
                            b.getCreatedAt()
                    );
                })
                .toList();
    }

    private void updateOrCreateTierDuringEventEdit(Event event, HostTicketTierInput tier) {
        TicketType ticketType;
        if (tier.ticketTypeId() != null) {
            ticketType = ticketTypeRepository.findById(tier.ticketTypeId())
                    .orElseThrow(() -> new ResourceNotFoundException("Ticket type not found with id: " + tier.ticketTypeId()));
        } else {
            String cleanName = tier.ticketTypeName().trim();
            ticketType = ticketTypeRepository.findByNameIgnoreCase(cleanName)
                    .orElseGet(() -> ticketTypeRepository.save(TicketType.builder()
                            .name(cleanName)
                            .description(trimToNull(tier.description()))
                            .active(true)
                            .build()));
        }

        Optional<EventInventory> existingOpt = eventInventoryRepository
                .findByEventIdAndTicketTypeId(event.getId(), ticketType.getId());

        if (existingOpt.isEmpty()) {
            EventInventory created = EventInventory.builder()
                    .event(event)
                    .ticketType(ticketType)
                    .price(tier.price())
                    .totalQuantity(tier.quantity())
                    .availableQuantity(tier.quantity())
                    .build();
            eventInventoryRepository.save(created);
            return;
        }

        EventInventory existing = existingOpt.get();
        long confirmedSold = bookingRepository.sumConfirmedQuantity(event.getId(), ticketType.getId());
        long activeHeld = ticketReservationRepository.sumActiveHeldQuantity(
                event.getId(), ticketType.getId(), Instant.now());
        long minimumAllowed = confirmedSold + activeHeld;

        if (tier.quantity() < minimumAllowed) {
            throw new InvalidBookingRequestException(
                    "Ticket capacity for '" + ticketType.getName() + "' cannot be less than sold tickets ("
                            + confirmedSold + ") + active reservations (" + activeHeld + ") = " + minimumAllowed);
        }

        existing.setPrice(tier.price());
        existing.setTotalQuantity(tier.quantity());
        existing.setAvailableQuantity((int) Math.max(0L, tier.quantity() - confirmedSold));
        eventInventoryRepository.save(existing);
    }

    private EventInventory upsertTierOnEvent(
            Event event,
            Long ticketTypeId,
            String ticketTypeName,
            String description,
            BigDecimal price,
            int quantity) {
        TicketType ticketType;
        if (ticketTypeId != null) {
            ticketType = ticketTypeRepository.findById(ticketTypeId)
                    .orElseThrow(() -> new ResourceNotFoundException("Ticket type not found with id: " + ticketTypeId));
        } else {
            if (ticketTypeName == null || ticketTypeName.isBlank()) {
                throw new InvalidBookingRequestException("Ticket tier name or ID is required");
            }
            String cleanName = ticketTypeName.trim();
            ticketType = ticketTypeRepository.findByNameIgnoreCase(cleanName)
                    .orElseGet(() -> ticketTypeRepository.save(TicketType.builder()
                            .name(cleanName)
                            .description(trimToNull(description))
                            .active(true)
                            .build()));
        }

        EventInventory inventory = eventInventoryRepository
                .findByEventIdAndTicketTypeId(event.getId(), ticketType.getId())
                .map(existing -> {
                    existing.setPrice(price);
                    existing.setTotalQuantity(existing.getTotalQuantity() + quantity);
                    existing.setAvailableQuantity(existing.getAvailableQuantity() + quantity);
                    return existing;
                })
                .orElseGet(() -> EventInventory.builder()
                        .event(event)
                        .ticketType(ticketType)
                        .price(price)
                        .totalQuantity(quantity)
                        .availableQuantity(quantity)
                        .build());

        return eventInventoryRepository.save(inventory);
    }

    private User requireActiveVerifiedHostOrAdmin(Long userId) {
        User user = requireActiveHostOrAdmin(userId);
        if (user.getRole() != UserRole.ADMIN && !user.isEmailVerified()) {
            throw new UnauthorizedReservationAccessException(
                    "Please verify your email address before creating or publishing events.");
        }
        return user;
    }

    private User requireActiveHostOrAdmin(Long userId) {
        User user = userRepository.findById(userId)
                .orElseThrow(() -> new ResourceNotFoundException("User not found with id: " + userId));
        if (!user.isActive()) {
            throw new UnauthorizedReservationAccessException("Host account is currently suspended");
        }
        if (user.getRole() != UserRole.HOST && user.getRole() != UserRole.ADMIN) {
            throw new UnauthorizedReservationAccessException("Host approval is required to manage events");
        }
        return user;
    }

    private Event requireOwnedEvent(Long hostUserId, Long eventId) {
        Event event = eventRepository.findWithHostById(eventId)
                .orElseThrow(() -> new ResourceNotFoundException("Event not found with id: " + eventId));
        if (event.getHost() == null || !event.getHost().getId().equals(hostUserId)) {
            throw new UnauthorizedReservationAccessException("You can only manage events that you host");
        }
        return event;
    }

    private Map<Long, Payment> loadPaymentsByBookingId(List<Booking> bookings) {
        if (bookings == null || bookings.isEmpty()) {
            return Map.of();
        }
        List<Long> bookingIds = bookings.stream().map(Booking::getId).toList();
        Map<Long, Payment> map = new HashMap<>();
        for (Payment p : paymentRepository.findByBookingIdIn(bookingIds)) {
            if (p.getBooking() != null) {
                map.put(p.getBooking().getId(), p);
            }
        }
        return map;
    }

    private HostEventSummaryResponse toHostEventSummary(
            Event event,
            List<Booking> bookings,
            Map<Long, Payment> paymentsByBookingId) {
        List<InventoryAvailabilityResponse> inventories = eventInventoryRepository
                .findAllByEventIdWithDetails(event.getId())
                .stream()
                .map(inventoryService::toAvailabilityResponse)
                .toList();

        int totalCapacity = inventories.stream().mapToInt(InventoryAvailabilityResponse::totalQuantity).sum();
        int availableTickets = inventories.stream().mapToInt(InventoryAvailabilityResponse::availableQuantity).sum();

        List<Booking> eligibleConfirmed = bookings.stream()
                .filter(b -> b.getStatus() == BookingStatus.CONFIRMED)
                .filter(b -> {
                    Payment pay = paymentsByBookingId.get(b.getId());
                    return pay == null || pay.getStatus() == PaymentStatus.CAPTURED;
                })
                .toList();
        int ticketsSold = eligibleConfirmed.stream().mapToInt(Booking::getQuantity).sum();
        BigDecimal revenue = eligibleConfirmed.stream()
                .map(Booking::getTotalAmount)
                .reduce(BigDecimal.ZERO, BigDecimal::add);

        return new HostEventSummaryResponse(
                event.getId(),
                event.getName(),
                event.getDescription(),
                event.getVenue(),
                event.getCity(),
                event.getEventDate(),
                event.getBookingOpensAt(),
                event.getStatus(),
                event.getCategory(),
                event.getBannerUrl(),
                event.isFeatured(),
                event.getRejectionReason(),
                totalCapacity,
                availableTickets,
                ticketsSold,
                eligibleConfirmed.size(),
                revenue,
                inventories,
                event.getCreatedAt(),
                event.getUpdatedAt()
        );
    }

    private String trimToNull(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }
}
