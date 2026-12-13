package com.peakpass.service;

import com.peakpass.dto.AdminBookingDetailResponse;
import com.peakpass.dto.AdminEventResponse;
import com.peakpass.dto.AdminOverviewResponse;
import com.peakpass.dto.AdminPaymentResponse;
import com.peakpass.dto.HostApplicationResponse;
import com.peakpass.dto.InventoryAvailabilityResponse;
import com.peakpass.dto.TicketTypeResponse;
import com.peakpass.dto.UpsertAdminEventRequest;
import com.peakpass.dto.UserResponse;
import com.peakpass.entity.Booking;
import com.peakpass.entity.Event;
import com.peakpass.entity.EventInventory;
import com.peakpass.entity.HostApplication;
import com.peakpass.entity.Payment;
import com.peakpass.entity.TicketReservation;
import com.peakpass.entity.TicketType;
import com.peakpass.entity.User;
import com.peakpass.enums.BookingStatus;
import com.peakpass.enums.EventStatus;
import com.peakpass.enums.HostApplicationStatus;
import com.peakpass.enums.PaymentStatus;
import com.peakpass.enums.UserRole;
import com.peakpass.exception.InvalidBookingRequestException;
import com.peakpass.exception.ResourceNotFoundException;
import com.peakpass.repository.BookingRepository;
import com.peakpass.repository.EventInventoryRepository;
import com.peakpass.repository.EventRepository;
import com.peakpass.repository.HostApplicationRepository;
import com.peakpass.repository.PaymentRepository;
import com.peakpass.repository.TicketReservationRepository;
import com.peakpass.repository.TicketTypeRepository;
import com.peakpass.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

@Service
@RequiredArgsConstructor
public class AdminManagementService {

    private final UserRepository userRepository;
    private final HostApplicationRepository hostApplicationRepository;
    private final EventRepository eventRepository;
    private final EventInventoryRepository eventInventoryRepository;
    private final TicketTypeRepository ticketTypeRepository;
    private final BookingRepository bookingRepository;
    private final PaymentRepository paymentRepository;
    private final TicketReservationRepository ticketReservationRepository;
    private final UserService userService;
    private final TicketTypeService ticketTypeService;
    private final HostApplicationService hostApplicationService;
    private final InventoryService inventoryService;

    private static final BigDecimal ADMIN_REVENUE_SHARE_RATE = new BigDecimal("0.20");

    @Transactional(readOnly = true)
    public AdminOverviewResponse getOverview() {
        List<Payment> eligibleCapturedPayments = paymentRepository
                .findByStatusWithDetailsOrderByCreatedAtDesc(PaymentStatus.CAPTURED)
                .stream()
                .filter(p -> p.getBooking() == null || p.getBooking().getStatus() == BookingStatus.CONFIRMED)
                .toList();
        BigDecimal grossTicketSales = eligibleCapturedPayments.stream()
                .map(Payment::getAmount)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal platformRevenueShare = grossTicketSales
                .multiply(ADMIN_REVENUE_SHARE_RATE)
                .setScale(2, RoundingMode.HALF_UP);

        List<EventInventory> allInventories = eventInventoryRepository.findAllWithDetails();
        long totalTicketsSold = allInventories.stream()
                .mapToLong(inv -> Math.max(0, inv.getTotalQuantity() - inv.getAvailableQuantity()))
                .sum();
        long totalTicketsAvailable = allInventories.stream()
                .mapToLong(inv -> Math.max(0, inv.getAvailableQuantity()))
                .sum();

        return new AdminOverviewResponse(
                userRepository.count(),
                userRepository.countByRole(UserRole.USER),
                userRepository.countByRole(UserRole.HOST),
                hostApplicationRepository.countByStatus(HostApplicationStatus.PENDING),
                eventRepository.count(),
                eventRepository.countByStatus(EventStatus.ACTIVE),
                eventRepository.countByStatus(EventStatus.PENDING_APPROVAL),
                bookingRepository.count(),
                bookingRepository.countByStatus(BookingStatus.CONFIRMED),
                totalTicketsSold,
                totalTicketsAvailable,
                eligibleCapturedPayments.size(),
                grossTicketSales,
                platformRevenueShare
        );
    }

    @Transactional(readOnly = true)
    public List<UserResponse> getUsers(UserRole role) {
        List<User> users = role != null
                ? userRepository.findByRoleOrderByCreatedAtDesc(role)
                : userRepository.findAllByOrderByCreatedAtDesc();
        return users.stream().map(userService::toResponse).toList();
    }

    @Transactional
    public UserResponse updateUserActive(Long actingAdminId, Long targetUserId, boolean active) {
        if (actingAdminId != null && actingAdminId.equals(targetUserId) && !active) {
            throw new InvalidBookingRequestException("Administrators cannot deactivate their own account");
        }
        User target = userRepository.findById(targetUserId)
                .orElseThrow(() -> new ResourceNotFoundException("User not found with id: " + targetUserId));
        if (target.getRole() == UserRole.ADMIN && !active) {
            throw new InvalidBookingRequestException("Administrator accounts cannot be suspended");
        }
        target.setActive(active);
        return userService.toResponse(userRepository.save(target));
    }

    @Transactional(readOnly = true)
    public List<HostApplicationResponse> getHostProfiles(HostApplicationStatus status) {
        List<HostApplication> apps = status != null
                ? hostApplicationRepository.findByStatusWithDetailsOrderByCreatedAtDesc(status)
                : hostApplicationRepository.findAllWithDetailsOrderByCreatedAtDesc();
        return apps.stream().map(hostApplicationService::toResponse).toList();
    }

    @Transactional(readOnly = true)
    public long getPendingHostApplicationCount() {
        return hostApplicationRepository.countByStatus(HostApplicationStatus.PENDING);
    }

    @Transactional
    public HostApplicationResponse approveHostApplication(Long adminUserId, Long applicationId) {
        HostApplication app = hostApplicationRepository.findWithDetailsById(applicationId)
                .orElseThrow(() -> new ResourceNotFoundException("Host application not found with id: " + applicationId));

        if (app.getStatus() != HostApplicationStatus.PENDING) {
            throw new InvalidBookingRequestException(
                    "Only pending host applications can be approved (current status: " + app.getStatus() + ")");
        }

        User admin = userRepository.findById(adminUserId)
                .orElseThrow(() -> new ResourceNotFoundException("Administrator not found with id: " + adminUserId));

        User applicant = app.getUser();
        if (applicant.getRole() == UserRole.ADMIN) {
            throw new InvalidBookingRequestException("Administrator account cannot be changed to HOST");
        }
        if (applicant.getRole() != UserRole.HOST) {
            applicant.setRole(UserRole.HOST);
            userRepository.save(applicant);
        }

        app.setStatus(HostApplicationStatus.APPROVED);
        app.setRejectionReason(null);
        app.setReviewedBy(admin);
        app.setReviewedAt(Instant.now());
        return hostApplicationService.toResponse(hostApplicationRepository.save(app));
    }

    @Transactional
    public HostApplicationResponse rejectHostApplication(Long adminUserId, Long applicationId, String reason) {
        HostApplication app = hostApplicationRepository.findWithDetailsById(applicationId)
                .orElseThrow(() -> new ResourceNotFoundException("Host application not found with id: " + applicationId));

        if (app.getStatus() != HostApplicationStatus.PENDING) {
            throw new InvalidBookingRequestException(
                    "Only pending host applications can be rejected (current status: " + app.getStatus() + ")");
        }

        User admin = userRepository.findById(adminUserId)
                .orElseThrow(() -> new ResourceNotFoundException("Administrator not found with id: " + adminUserId));

        app.setStatus(HostApplicationStatus.REJECTED);
        app.setRejectionReason(reason.trim());
        app.setReviewedBy(admin);
        app.setReviewedAt(Instant.now());
        return hostApplicationService.toResponse(hostApplicationRepository.save(app));
    }

    @Transactional(readOnly = true)
    public List<AdminEventResponse> getAllEvents() {
        List<Event> events = eventRepository.findAllWithHostOrderByCreatedAtDesc();
        Map<Long, List<EventInventory>> invByEvent = new HashMap<>();
        for (EventInventory inv : eventInventoryRepository.findAllWithDetails()) {
            invByEvent.computeIfAbsent(inv.getEvent().getId(), k -> new ArrayList<>()).add(inv);
        }

        return events.stream()
                .map(ev -> toAdminEventResponse(ev, invByEvent.getOrDefault(ev.getId(), List.of())))
                .toList();
    }

    @Transactional
    public AdminEventResponse editEvent(Long eventId, UpsertAdminEventRequest request) {
        Event event = eventRepository.findWithHostById(eventId)
                .orElseThrow(() -> new ResourceNotFoundException("Event not found with id: " + eventId));

        event.setName(request.name().trim());
        event.setDescription(trimToNull(request.description()));
        event.setVenue(request.venue().trim());
        event.setCity(trimToNull(request.city()));
        event.setEventDate(request.eventDate());
        event.setBookingOpensAt(request.bookingOpensAt());
        if (request.category() != null && !request.category().isBlank()) {
            event.setCategory(request.category().trim());
        }
        event.setBannerUrl(trimToNull(request.bannerUrl()));
        if (request.featured() != null) {
            event.setFeatured(request.featured());
        }

        Event saved = eventRepository.save(event);
        return toAdminEventResponse(saved, eventInventoryRepository.findAllByEventIdWithDetails(eventId));
    }

    @Transactional
    public void removeEvent(Long eventId) {
        Event event = eventRepository.findById(eventId)
                .orElseThrow(() -> new ResourceNotFoundException("Event not found with id: " + eventId));

        if (bookingRepository.existsByEventId(eventId) || ticketReservationRepository.existsByEventId(eventId)) {
            throw new InvalidBookingRequestException(
                    "Cannot delete event #" + eventId + " because it has existing bookings or reservations. Unpublish it instead.");
        }

        List<EventInventory> inventories = eventInventoryRepository.findAllByEventIdWithDetails(eventId);
        eventInventoryRepository.deleteAll(inventories);
        eventRepository.delete(event);
    }

    @Transactional
    public AdminEventResponse approveAndPublishEvent(Long adminUserId, Long eventId) {
        Event event = eventRepository.findWithHostById(eventId)
                .orElseThrow(() -> new ResourceNotFoundException("Event not found with id: " + eventId));

        if (event.getStatus() == EventStatus.CANCELLED || event.getStatus() == EventStatus.COMPLETED) {
            throw new InvalidBookingRequestException("Cannot publish an event in status: " + event.getStatus());
        }

        List<EventInventory> inventories = eventInventoryRepository.findAllByEventIdWithDetails(eventId);
        int totalCap = inventories.stream().mapToInt(EventInventory::getTotalQuantity).sum();
        if (inventories.isEmpty() || totalCap < 1) {
            throw new InvalidBookingRequestException(
                    "Event must have at least one ticket tier with capacity before publishing");
        }

        event.setStatus(EventStatus.ACTIVE);
        event.setRejectionReason(null);
        event.setReviewedByUserId(adminUserId);
        event.setReviewedAt(Instant.now());
        Event saved = eventRepository.save(event);

        for (EventInventory inv : inventories) {
            inventoryService.syncRedisSafely(saved.getId(), inv.getTicketType().getId());
        }
        return toAdminEventResponse(saved, inventories);
    }

    @Transactional
    public AdminEventResponse rejectEvent(Long adminUserId, Long eventId, String reason) {
        Event event = eventRepository.findWithHostById(eventId)
                .orElseThrow(() -> new ResourceNotFoundException("Event not found with id: " + eventId));

        if (event.getStatus() == EventStatus.COMPLETED) {
            throw new InvalidBookingRequestException("Completed events cannot be rejected");
        }

        event.setStatus(EventStatus.REJECTED);
        event.setRejectionReason(reason.trim());
        event.setReviewedByUserId(adminUserId);
        event.setReviewedAt(Instant.now());
        Event saved = eventRepository.save(event);
        return toAdminEventResponse(saved, eventInventoryRepository.findAllByEventIdWithDetails(eventId));
    }

    @Transactional
    public AdminEventResponse unpublishEvent(Long adminUserId, Long eventId) {
        Event event = eventRepository.findWithHostById(eventId)
                .orElseThrow(() -> new ResourceNotFoundException("Event not found with id: " + eventId));

        if (event.getStatus() != EventStatus.ACTIVE) {
            throw new InvalidBookingRequestException("Only published (ACTIVE) events can be unpublished");
        }

        event.setStatus(EventStatus.UNPUBLISHED);
        event.setReviewedByUserId(adminUserId);
        event.setReviewedAt(Instant.now());
        Event saved = eventRepository.save(event);
        return toAdminEventResponse(saved, eventInventoryRepository.findAllByEventIdWithDetails(eventId));
    }

    @Transactional
    public AdminEventResponse setEventFeatured(Long eventId, boolean featured) {
        Event event = eventRepository.findWithHostById(eventId)
                .orElseThrow(() -> new ResourceNotFoundException("Event not found with id: " + eventId));
        event.setFeatured(featured);
        Event saved = eventRepository.save(event);
        return toAdminEventResponse(saved, eventInventoryRepository.findAllByEventIdWithDetails(eventId));
    }

    @Transactional(readOnly = true)
    public List<TicketTypeResponse> getAllTicketTypesForAdmin() {
        return ticketTypeRepository.findAll().stream()
                .map(ticketTypeService::toResponse)
                .toList();
    }

    @Transactional
    public TicketTypeResponse setTicketTypeActive(Long ticketTypeId, boolean active) {
        TicketType ticketType = ticketTypeRepository.findById(ticketTypeId)
                .orElseThrow(() -> new ResourceNotFoundException("Ticket type not found with id: " + ticketTypeId));
        ticketType.setActive(active);
        return ticketTypeService.toResponse(ticketTypeRepository.save(ticketType));
    }

    @Transactional(readOnly = true)
    public List<AdminBookingDetailResponse> getDetailedBookings(
            String search,
            BookingStatus status,
            Long eventId) {
        List<Booking> bookings = eventId != null
                ? bookingRepository.findHistoryByEventId(eventId)
                : bookingRepository.findAllHistory();

        Map<Long, Payment> paymentsByBookingId = new HashMap<>();
        for (Payment p : paymentRepository.findAllWithDetailsOrderByCreatedAtDesc()) {
            if (p.getBooking() != null) {
                paymentsByBookingId.put(p.getBooking().getId(), p);
            }
        }

        Map<String, TicketReservation> reservationsById = new HashMap<>();
        for (TicketReservation tr : ticketReservationRepository.findAllWithDetailsOrderByCreatedAtDesc()) {
            reservationsById.put(tr.getReservationId(), tr);
        }

        String q = search != null && !search.isBlank() ? search.trim().toLowerCase() : null;

        return bookings.stream()
                .filter(b -> status == null || b.getStatus() == status)
                .filter(b -> q == null
                        || b.getBookingReference().toLowerCase().contains(q)
                        || b.getUser().getEmail().toLowerCase().contains(q)
                        || b.getUser().getFullName().toLowerCase().contains(q)
                        || b.getEvent().getName().toLowerCase().contains(q)
                        || (b.getReservationId() != null && b.getReservationId().toLowerCase().contains(q)))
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

    @Transactional(readOnly = true)
    public List<AdminPaymentResponse> getPayments(PaymentStatus status) {
        List<Payment> payments = status != null
                ? paymentRepository.findByStatusWithDetailsOrderByCreatedAtDesc(status)
                : paymentRepository.findAllWithDetailsOrderByCreatedAtDesc();

        return payments.stream()
                .map(p -> new AdminPaymentResponse(
                        p.getId(),
                        p.getPaymentReference(),
                        p.getReservationId(),
                        p.getUser().getId(),
                        p.getUser().getEmail(),
                        p.getBooking() != null ? p.getBooking().getId() : null,
                        p.getBooking() != null ? p.getBooking().getBookingReference() : null,
                        p.getRazorpayOrderId(),
                        p.getRazorpayPaymentId(),
                        p.getAmount(),
                        p.getCurrency(),
                        p.getStatus(),
                        p.getRefundStatus(),
                        p.getRazorpayRefundId(),
                        p.getRefundFailureReason(),
                        p.getFailureReason(),
                        p.getVerifiedAt(),
                        p.getCapturedAt(),
                        p.getRefundInitiatedAt(),
                        p.getRefundedAt(),
                        p.getCreatedAt()
                ))
                .toList();
    }

    private AdminEventResponse toAdminEventResponse(Event event, List<EventInventory> rawInventories) {
        List<InventoryAvailabilityResponse> inventories = rawInventories.stream()
                .map(inventoryService::toAvailabilityResponse)
                .toList();

        int totalCapacity = inventories.stream().mapToInt(InventoryAvailabilityResponse::totalQuantity).sum();
        int availableTickets = inventories.stream().mapToInt(InventoryAvailabilityResponse::availableQuantity).sum();
        int ticketsSold = inventories.stream().mapToInt(InventoryAvailabilityResponse::soldQuantity).sum();

        return new AdminEventResponse(
                event.getId(),
                event.getName(),
                event.getDescription(),
                event.getVenue(),
                event.getCity(),
                event.getEventDate(),
                event.getStatus(),
                event.getCategory(),
                event.getBannerUrl(),
                event.isFeatured(),
                event.getHost() != null ? event.getHost().getId() : null,
                event.getHost() != null ? event.getHost().getFullName() : "PeakPass Platform",
                event.getHost() != null ? event.getHost().getEmail() : null,
                event.getRejectionReason(),
                totalCapacity,
                availableTickets,
                ticketsSold,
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
