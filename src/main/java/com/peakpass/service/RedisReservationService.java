package com.peakpass.service;

import com.peakpass.config.RedisReservationProperties;
import com.peakpass.dto.BookingRequest;
import com.peakpass.dto.BookingResponse;
import com.peakpass.dto.ReservationResponse;
import com.peakpass.entity.Booking;
import com.peakpass.entity.EventInventory;
import com.peakpass.entity.TicketReservation;
import com.peakpass.entity.User;
import com.peakpass.enums.ReservationStatus;
import com.peakpass.exception.InsufficientInventoryException;
import com.peakpass.exception.InvalidBookingRequestException;
import com.peakpass.exception.RedisUnavailableException;
import com.peakpass.exception.ReservationExpiredException;
import com.peakpass.exception.ReservationStateException;
import com.peakpass.exception.ResourceNotFoundException;
import com.peakpass.exception.UnauthorizedReservationAccessException;
import com.peakpass.repository.BookingRepository;
import com.peakpass.repository.EventInventoryRepository;
import com.peakpass.repository.TicketReservationRepository;
import com.peakpass.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

@Slf4j
@Service
@RequiredArgsConstructor
public class RedisReservationService {

    private final UserRepository userRepository;
    private final EventInventoryRepository eventInventoryRepository;
    private final TicketReservationRepository ticketReservationRepository;
    private final BookingRepository bookingRepository;
    private final RedisReservationGateway redisGateway;
    private final RedisInventorySyncService inventorySyncService;
    private final ReservationExpirationWorker expirationWorker;
    private final RedisReservationProperties properties;

    public ReservationResponse reserve(BookingRequest request, String rawIdempotencyKey) {
        BookingSupport.validateBookingRequest(request);
        String idempotencyKey = normalizeIdempotencyKey(rawIdempotencyKey);

        if (idempotencyKey != null) {
            Optional<TicketReservation> existing = ticketReservationRepository
                    .findWithDetailsByUserIdAndIdempotencyKey(request.userId(), idempotencyKey);
            if (existing.isPresent()) {
                ensureSameRequestPayload(existing.get(), request);
                log.info("[V3] Returning idempotent reservationId={} for userId={}",
                        existing.get().getReservationId(), request.userId());
                return toReservationResponse(existing.get());
            }
        }

        User user = userRepository.findById(request.userId())
                .orElseThrow(() -> new ResourceNotFoundException("User not found with id: " + request.userId()));
        if (!user.isActive()) {
            throw new UnauthorizedReservationAccessException("Account has been suspended by an administrator");
        }

        EventInventory inventory = eventInventoryRepository
                .findWithDetailsByEventIdAndTicketTypeId(request.eventId(), request.ticketTypeId())
                .orElseThrow(() -> new ResourceNotFoundException(
                        "Inventory not found for eventId=" + request.eventId()
                                + ", ticketTypeId=" + request.ticketTypeId()));

        BookingSupport.validateEventActive(inventory.getEvent());
        if (!inventory.getTicketType().isActive()) {
            throw new InvalidBookingRequestException(
                    "Ticket type '" + inventory.getTicketType().getName() + "' is not active for booking");
        }

        String reservationId = "RES-" + UUID.randomUUID().toString().replace("-", "").substring(0, 16).toUpperCase();
        Instant now = Instant.now();
        Instant expiresAt = now.plusSeconds(Math.max(1L, properties.getReservationTtlSeconds()));
        BigDecimal unitPrice = inventory.getPrice();
        BigDecimal totalAmount = unitPrice.multiply(BigDecimal.valueOf(request.quantity()));

        RedisReservationGateway.ReserveScriptResult luaResult = redisGateway.reserveTickets(
                reservationId,
                user.getId(),
                inventory.getEvent().getId(),
                inventory.getTicketType().getId(),
                request.quantity(),
                unitPrice,
                now,
                expiresAt,
                idempotencyKey
        );

        if (luaResult.outcome() == RedisReservationGateway.ReserveOutcome.NOT_INITIALIZED) {
            inventorySyncService.initializeIfAbsent(inventory);
            luaResult = redisGateway.reserveTickets(
                    reservationId,
                    user.getId(),
                    inventory.getEvent().getId(),
                    inventory.getTicketType().getId(),
                    request.quantity(),
                    unitPrice,
                    now,
                    expiresAt,
                    idempotencyKey
            );
        }

        if (luaResult.outcome() == RedisReservationGateway.ReserveOutcome.IDEMPOTENCY_CONFLICT) {
            throw new ReservationStateException(
                    "Idempotency-Key was already used with a different booking request");
        }

        if (luaResult.outcome() == RedisReservationGateway.ReserveOutcome.DUPLICATE) {
            String existingReservationId = luaResult.detail();
            TicketReservation existing = ticketReservationRepository
                    .findWithDetailsByReservationId(existingReservationId)
                    .orElseThrow(() -> new ReservationStateException(
                            "Duplicate reservation in progress for idempotency key; please retry"));
            ensureSameRequestPayload(existing, request);
            return toReservationResponse(existing);
        }

        if (luaResult.outcome() == RedisReservationGateway.ReserveOutcome.INSUFFICIENT) {
            log.warn("[V3] Insufficient Redis inventory for eventId={}, ticketTypeId={}, requested={}, available={}",
                    request.eventId(), request.ticketTypeId(), request.quantity(), luaResult.detail());
            throw new InsufficientInventoryException(
                    "Insufficient tickets available in Redis. Requested: " + request.quantity()
                            + ", available: " + luaResult.detail());
        }

        TicketReservation reservation = TicketReservation.builder()
                .reservationId(reservationId)
                .idempotencyKey(idempotencyKey)
                .user(user)
                .event(inventory.getEvent())
                .ticketType(inventory.getTicketType())
                .eventInventory(inventory)
                .quantity(request.quantity())
                .unitPrice(unitPrice)
                .totalAmount(totalAmount)
                .status(ReservationStatus.HELD)
                .inventoryReleased(false)
                .expiresAt(expiresAt)
                .build();

        try {
            TicketReservation saved = ticketReservationRepository.save(reservation);
            log.info("[V3] Reserved reservationId={} for userId={}, eventId={}, ticketTypeId={}, qty={}, redisRemaining={}",
                    saved.getReservationId(), user.getId(), request.eventId(), request.ticketTypeId(),
                    request.quantity(), luaResult.detail());
            return toReservationResponse(saved);
        } catch (DataIntegrityViolationException ex) {
            compensateRedisRelease(reservationId, user.getId(), idempotencyKey, inventory, request.quantity());
            if (idempotencyKey != null) {
                Optional<TicketReservation> existing = ticketReservationRepository
                        .findWithDetailsByUserIdAndIdempotencyKey(request.userId(), idempotencyKey);
                if (existing.isPresent()) {
                    ensureSameRequestPayload(existing.get(), request);
                    return toReservationResponse(existing.get());
                }
            }
            throw ex;
        } catch (RuntimeException ex) {
            compensateRedisRelease(reservationId, user.getId(), idempotencyKey, inventory, request.quantity());
            throw ex;
        }
    }

    @Transactional(noRollbackFor = ReservationExpiredException.class)
    public BookingResponse confirmReservation(String reservationId, Long userId) {
        if (userId == null) {
            throw new InvalidBookingRequestException("User ID is required to confirm a reservation");
        }

        TicketReservation reservation = ticketReservationRepository.findByReservationIdForUpdate(reservationId)
                .orElseThrow(() -> new ResourceNotFoundException("Reservation not found: " + reservationId));

        if (!reservation.getUser().getId().equals(userId)) {
            throw new UnauthorizedReservationAccessException(
                    "User " + userId + " is not authorized to confirm reservation " + reservationId);
        }

        if (reservation.getStatus() == ReservationStatus.CONFIRMED && reservation.getBooking() != null) {
            log.info("[V3] Idempotent confirm hit for reservationId={}, bookingReference={}",
                    reservationId, reservation.getBooking().getBookingReference());
            return BookingSupport.toBookingResponse(reservation.getBooking());
        }

        if (reservation.getStatus() == ReservationStatus.EXPIRED) {
            throw new ReservationExpiredException("Reservation " + reservationId + " has already expired");
        }

        if (reservation.getStatus() != ReservationStatus.HELD) {
            throw new ReservationStateException(
                    "Reservation " + reservationId + " cannot be confirmed in status: " + reservation.getStatus());
        }

        if (!reservation.getExpiresAt().isAfter(Instant.now())) {
            tryExpireLockedSafely(reservation);
            throw new ReservationExpiredException("Reservation " + reservationId + " has expired");
        }

        BookingSupport.validateEventActive(reservation.getEvent());

        int updatedRows = eventInventoryRepository.decrementAvailableQuantityAtomically(
                reservation.getEventInventory().getId(), reservation.getQuantity());
        if (updatedRows == 0) {
            throw new InsufficientInventoryException(
                    "MySQL inventory could not satisfy confirmation for reservation " + reservationId);
        }

        Booking booking = BookingSupport.buildConfirmedBooking(
                reservation.getUser(),
                reservation.getEventInventory(),
                reservation.getQuantity()
        );
        booking.setReservationId(reservation.getReservationId());
        Booking savedBooking = bookingRepository.save(booking);

        reservation.setStatus(ReservationStatus.CONFIRMED);
        reservation.setBooking(savedBooking);
        ticketReservationRepository.save(reservation);

        try {
            redisGateway.confirmReservation(reservationId, savedBooking.getBookingReference());
        } catch (RedisUnavailableException ex) {
            log.warn("[V3] MySQL booking confirmed ({}), but Redis status sync failed for reservationId={}: {}",
                    savedBooking.getBookingReference(), reservationId, ex.getMessage());
        }

        log.info("[V3] Confirmed reservationId={} -> bookingReference={}",
                reservationId, savedBooking.getBookingReference());

        return BookingSupport.toBookingResponse(savedBooking);
    }

    @Transactional(noRollbackFor = ReservationExpiredException.class)
    public ReservationResponse cancelReservation(String reservationId, Long userId) {
        if (userId == null) {
            throw new InvalidBookingRequestException("User ID is required to cancel a reservation");
        }

        TicketReservation reservation = ticketReservationRepository.findByReservationIdForUpdate(reservationId)
                .orElseThrow(() -> new ResourceNotFoundException("Reservation not found: " + reservationId));

        if (!reservation.getUser().getId().equals(userId)) {
            throw new UnauthorizedReservationAccessException(
                    "User " + userId + " is not authorized to cancel reservation " + reservationId);
        }

        if (reservation.getStatus() == ReservationStatus.CANCELLED) {
            log.info("[V3] Idempotent cancel hit for already-cancelled reservationId={}", reservationId);
            return toReservationResponse(reservation);
        }

        if (reservation.getStatus() == ReservationStatus.CONFIRMED) {
            throw new ReservationStateException("Confirmed reservation " + reservationId + " cannot be cancelled");
        }

        if (reservation.getStatus() == ReservationStatus.EXPIRED) {
            throw new ReservationExpiredException("Reservation " + reservationId + " has already expired");
        }

        if (reservation.getStatus() != ReservationStatus.HELD) {
            throw new ReservationStateException(
                    "Reservation " + reservationId + " cannot be cancelled in status: " + reservation.getStatus());
        }

        if (!reservation.getExpiresAt().isAfter(Instant.now())) {
            tryExpireLockedSafely(reservation);
            throw new ReservationExpiredException("Reservation " + reservationId + " has already expired");
        }

        redisGateway.releaseTickets(
                reservation.getReservationId(),
                reservation.getEvent().getId(),
                reservation.getTicketType().getId(),
                reservation.getQuantity(),
                ReservationStatus.CANCELLED
        );

        reservation.setStatus(ReservationStatus.CANCELLED);
        reservation.setInventoryReleased(true);
        TicketReservation saved = ticketReservationRepository.save(reservation);

        log.info("[V3] Cancelled reservationId={}, released quantity={}", reservationId, reservation.getQuantity());
        return toReservationResponse(saved);
    }

    public ReservationResponse getReservation(String reservationId, Long userId) {
        TicketReservation reservation = ticketReservationRepository.findWithDetailsByReservationId(reservationId)
                .orElseThrow(() -> new ResourceNotFoundException("Reservation not found: " + reservationId));

        if (userId != null && !reservation.getUser().getId().equals(userId)) {
            throw new UnauthorizedReservationAccessException(
                    "User " + userId + " is not authorized to view reservation " + reservationId);
        }

        if (reservation.getStatus() == ReservationStatus.HELD
                && !reservation.getExpiresAt().isAfter(Instant.now())) {
            if (tryExpireSafely(reservation)) {
                reservation = ticketReservationRepository.findWithDetailsByReservationId(reservationId)
                        .orElse(reservation);
            }
        }

        return toReservationResponse(reservation);
    }

    private boolean tryExpireSafely(TicketReservation reservation) {
        try {
            return expirationWorker.expireSingleReservation(reservation.getId());
        } catch (RedisUnavailableException ex) {
            log.warn("[V3] Could not expire reservationId={} in Redis: {}",
                    reservation.getReservationId(), ex.getMessage());
            return false;
        }
    }

    private boolean tryExpireLockedSafely(TicketReservation reservation) {
        try {
            return expirationWorker.expireHeldReservationInCurrentTransaction(reservation);
        } catch (RedisUnavailableException ex) {
            log.warn("[V3] Could not expire reservationId={} in Redis: {}",
                    reservation.getReservationId(), ex.getMessage());
            return false;
        }
    }

    private void ensureSameRequestPayload(TicketReservation existing, BookingRequest request) {
        if (!existing.getEvent().getId().equals(request.eventId())
                || !existing.getTicketType().getId().equals(request.ticketTypeId())
                || !existing.getQuantity().equals(request.quantity())) {
            throw new ReservationStateException(
                    "Idempotency-Key was already used with a different booking request");
        }
    }

    private void compensateRedisRelease(
            String reservationId,
            Long userId,
            String idempotencyKey,
            EventInventory inventory,
            int quantity) {
        try {
            redisGateway.releaseTickets(
                    reservationId,
                    inventory.getEvent().getId(),
                    inventory.getTicketType().getId(),
                    quantity,
                    ReservationStatus.FAILED
            );
            redisGateway.clearIdempotencyKeyIfMatches(userId, idempotencyKey, reservationId);
            log.warn("[V3] Compensated Redis inventory for failed MySQL reservationId={}", reservationId);
        } catch (RuntimeException releaseEx) {
            log.error("[V3] CRITICAL: Failed to compensate Redis inventory for reservationId={} after MySQL failure; reconciliation required",
                    reservationId, releaseEx);
        }
    }

    private String normalizeIdempotencyKey(String rawKey) {
        if (rawKey == null || rawKey.isBlank()) {
            return null;
        }
        String trimmed = rawKey.trim();
        if (trimmed.length() > 128) {
            throw new InvalidBookingRequestException("Idempotency-Key must not exceed 128 characters");
        }
        return trimmed;
    }

    private ReservationResponse toReservationResponse(TicketReservation reservation) {
        Long bookingId = reservation.getBooking() != null ? reservation.getBooking().getId() : null;
        String bookingRef = reservation.getBooking() != null ? reservation.getBooking().getBookingReference() : null;
        return new ReservationResponse(
                reservation.getReservationId(),
                reservation.getUser().getId(),
                reservation.getEvent().getId(),
                reservation.getTicketType().getId(),
                reservation.getQuantity(),
                reservation.getUnitPrice(),
                reservation.getTotalAmount(),
                reservation.getStatus(),
                reservation.getCreatedAt(),
                reservation.getExpiresAt(),
                bookingId,
                bookingRef
        );
    }
}
