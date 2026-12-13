package com.peakpass.service;

import com.peakpass.dto.BookingResponse;
import com.peakpass.dto.TicketVerificationResponse;
import com.peakpass.entity.Booking;
import com.peakpass.entity.Event;
import com.peakpass.entity.Payment;
import com.peakpass.enums.BookingStatus;
import com.peakpass.enums.UserRole;
import com.peakpass.exception.InvalidBookingRequestException;
import com.peakpass.exception.ReservationStateException;
import com.peakpass.exception.ResourceNotFoundException;
import com.peakpass.exception.UnauthorizedReservationAccessException;
import com.peakpass.repository.BookingRepository;
import com.peakpass.repository.EventInventoryRepository;
import com.peakpass.repository.EventRepository;
import com.peakpass.repository.PaymentRepository;
import com.peakpass.repository.UserRepository;
import com.peakpass.security.PeakPassUserPrincipal;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;

@Slf4j
@Service
@RequiredArgsConstructor
public class BookingQueryService {

    private final BookingRepository bookingRepository;
    private final UserRepository userRepository;
    private final EventRepository eventRepository;
    private final EventInventoryRepository eventInventoryRepository;
    private final PaymentRepository paymentRepository;
    private final PaymentService paymentService;

    @Autowired(required = false)
    private RedisInventorySyncService redisInventorySyncService;

    @Transactional(readOnly = true)
    public BookingResponse getBookingById(Long bookingId) {
        Booking booking = bookingRepository.findDetailedById(bookingId)
                .orElseThrow(() -> new ResourceNotFoundException("Booking not found with id: " + bookingId));
        Payment payment = paymentRepository.findWithDetailsByBookingId(booking.getId()).orElse(null);
        return BookingSupport.toBookingResponse(booking, payment);
    }

    @Transactional(readOnly = true)
    public BookingResponse getBookingByIdForPrincipal(Long bookingId, PeakPassUserPrincipal principal) {
        Booking booking = bookingRepository.findDetailedById(bookingId)
                .orElseThrow(() -> new ResourceNotFoundException("Booking not found with id: " + bookingId));

        if (principal != null && principal.role() != UserRole.ADMIN) {
            boolean isBookingOwner = booking.getUser().getId().equals(principal.userId());
            boolean isEventHost = principal.role() == UserRole.HOST
                    && booking.getEvent().getHost() != null
                    && booking.getEvent().getHost().getId().equals(principal.userId());
            if (!isBookingOwner && !isEventHost) {
                throw new UnauthorizedReservationAccessException(
                        "User " + principal.userId() + " is not authorized to view booking " + bookingId);
            }
        }
        Payment payment = paymentRepository.findWithDetailsByBookingId(booking.getId()).orElse(null);
        return BookingSupport.toBookingResponse(booking, payment);
    }

    @Transactional(readOnly = true)
    public List<BookingResponse> getBookingHistory(Long userId, Long eventId) {
        List<Booking> bookings;
        if (userId != null) {
            if (!userRepository.existsById(userId)) {
                throw new ResourceNotFoundException("User not found with id: " + userId);
            }
            bookings = bookingRepository.findHistoryByUserId(userId);
        } else if (eventId != null) {
            if (!eventRepository.existsById(eventId)) {
                throw new ResourceNotFoundException("Event not found with id: " + eventId);
            }
            bookings = bookingRepository.findHistoryByEventId(eventId);
        } else {
            bookings = bookingRepository.findAllHistory();
        }

        if (bookings.isEmpty()) {
            return List.of();
        }

        Map<Long, Payment> paymentsByBookingId = new HashMap<>();
        List<Long> bookingIds = bookings.stream().map(Booking::getId).toList();
        for (Payment p : paymentRepository.findByBookingIdIn(bookingIds)) {
            if (p.getBooking() != null) {
                paymentsByBookingId.put(p.getBooking().getId(), p);
            }
        }

        return bookings.stream()
                .map(b -> BookingSupport.toBookingResponse(b, paymentsByBookingId.get(b.getId())))
                .toList();
    }

    @Transactional(readOnly = true)
    public List<BookingResponse> getBookingHistoryForPrincipal(
            Long userId,
            Long eventId,
            PeakPassUserPrincipal principal) {
        if (principal == null || principal.role() == UserRole.ADMIN) {
            return getBookingHistory(userId, eventId);
        }
        if (principal.role() == UserRole.HOST && eventId != null) {
            Event event = eventRepository.findWithHostById(eventId)
                    .orElseThrow(() -> new ResourceNotFoundException("Event not found with id: " + eventId));
            if (event.getHost() == null || !event.getHost().getId().equals(principal.userId())) {
                throw new UnauthorizedReservationAccessException("You can only view bookings for events you host");
            }
            return getBookingHistory(null, eventId);
        }
        if (eventId != null) {
            throw new UnauthorizedReservationAccessException("Only hosts of the event or admins can view event bookings");
        }
        if (userId != null && !userId.equals(principal.userId())) {
            throw new UnauthorizedReservationAccessException("Cannot view booking history for another user");
        }
        return getBookingHistory(principal.userId(), null);
    }

    @Transactional
    public BookingResponse cancelConfirmedBooking(Long bookingId, Long actingUserId, boolean isAdmin) {
        Booking booking = bookingRepository.findDetailedById(bookingId)
                .orElseThrow(() -> new ResourceNotFoundException("Booking not found with id: " + bookingId));

        if (!isAdmin && !booking.getUser().getId().equals(actingUserId)) {
            throw new UnauthorizedReservationAccessException(
                    "User " + actingUserId + " is not authorized to cancel booking " + bookingId);
        }

        if (booking.getStatus() == BookingStatus.CANCELLED) {
            Payment existingPayment = paymentRepository.findWithDetailsByBookingId(booking.getId()).orElse(null);
            return BookingSupport.toBookingResponse(booking, existingPayment);
        }

        if (booking.getStatus() != BookingStatus.CONFIRMED) {
            throw new InvalidBookingRequestException("Only confirmed bookings can be cancelled");
        }

        if (!booking.getEvent().getEventDate().isAfter(LocalDateTime.now())) {
            throw new InvalidBookingRequestException("Cannot cancel a booking for an event that has already started");
        }

        booking.setStatus(BookingStatus.CANCELLED);
        booking.setCancelledAt(Instant.now());
        booking.setCancellationReason(isAdmin ? "Cancelled by administrator" : "Cancelled by booking holder");
        Booking saved = bookingRepository.save(booking);
        eventInventoryRepository.incrementAvailableQuantityAtomically(
                booking.getEventInventory().getId(), booking.getQuantity());

        if (redisInventorySyncService != null) {
            try {
                redisInventorySyncService.initializeInventory(
                        booking.getEvent().getId(), booking.getTicketType().getId(), true);
            } catch (Exception ex) {
                log.warn("Could not reconcile Redis inventory after booking cancellation bookingId={}: {}",
                        bookingId, ex.getMessage());
            }
        }

        Payment refundResult = paymentService.initiateRefundForCancelledBooking(
                saved,
                "Ticket cancelled (" + saved.getBookingReference() + ")"
        );
        return BookingSupport.toBookingResponse(saved, refundResult);
    }

    @Transactional
    public TicketVerificationResponse verifyAndCheckInTicket(
            String rawTokenOrCode,
            PeakPassUserPrincipal principal) {
        if (principal == null || (principal.role() != UserRole.ADMIN && principal.role() != UserRole.HOST)) {
            throw new UnauthorizedReservationAccessException(
                    "Only administrators or event hosts can verify entry tickets");
        }

        String input = rawTokenOrCode != null ? rawTokenOrCode.trim() : "";
        if (input.isEmpty()) {
            throw new InvalidBookingRequestException("Ticket QR token or entry code is required");
        }

        String normalizedCode = input.replace("-", "").replace(" ", "").toUpperCase(Locale.ROOT);
        Optional<Booking> lookup = bookingRepository.findDetailedByTicketVerificationToken(input);
        if (lookup.isEmpty()) {
            lookup = bookingRepository.findDetailedByEntryCode(normalizedCode);
        }

        Booking booking = lookup.orElseThrow(() ->
                new ResourceNotFoundException("Invalid or unrecognized ticket QR token or entry code"));

        if (principal.role() == UserRole.HOST) {
            boolean ownsEvent = booking.getEvent().getHost() != null
                    && booking.getEvent().getHost().getId().equals(principal.userId());
            if (!ownsEvent) {
                throw new UnauthorizedReservationAccessException(
                        "You can only verify entry tickets for events you host");
            }
        }

        if (booking.getStatus() != BookingStatus.CONFIRMED) {
            throw new ReservationStateException(
                    "Ticket " + booking.getBookingReference() + " is not valid for entry (status: "
                            + booking.getStatus() + ")");
        }

        if (booking.isEntryUsed()) {
            throw new ReservationStateException(
                    "Ticket " + booking.getBookingReference() + " has already been used for entry");
        }

        Instant usedAt = Instant.now();
        int updatedRows = bookingRepository.markEntryUsedAtomically(
                booking.getId(), usedAt, principal.userId());
        if (updatedRows == 0) {
            throw new ReservationStateException(
                    "Ticket " + booking.getBookingReference() + " has already been used or is no longer confirmed");
        }

        log.info("[TicketCheckIn] Verified bookingReference={} for eventId={} by userId={}",
                booking.getBookingReference(), booking.getEvent().getId(), principal.userId());

        return new TicketVerificationResponse(
                true,
                "VALID_ENTRY",
                "Ticket verified. Entry granted.",
                booking.getBookingReference(),
                booking.getEvent().getName(),
                booking.getEvent().getVenue(),
                booking.getEvent().getEventDate(),
                booking.getTicketType().getName(),
                booking.getQuantity(),
                booking.getEntryCode(),
                true,
                usedAt
        );
    }
}
