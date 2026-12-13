package com.peakpass.controller;

import com.peakpass.config.RedisReservationProperties;
import com.peakpass.dto.BookingRequest;
import com.peakpass.dto.BookingResponse;
import com.peakpass.dto.InitializeRedisInventoryRequest;
import com.peakpass.dto.RedisAvailabilityResponse;
import com.peakpass.dto.ReservationActionRequest;
import com.peakpass.dto.ReservationResponse;
import com.peakpass.enums.UserRole;
import com.peakpass.exception.InvalidBookingRequestException;
import com.peakpass.exception.UnauthorizedReservationAccessException;
import com.peakpass.security.PeakPassUserPrincipal;
import com.peakpass.service.RedisInventorySyncService;
import com.peakpass.service.RedisReservationService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;

@RestController
@RequestMapping("/api/bookings/v3")
@RequiredArgsConstructor
public class BookingV3Controller {

    private final RedisReservationService redisReservationService;
    private final RedisInventorySyncService redisInventorySyncService;
    private final RedisReservationProperties properties;

    @PostMapping("/reserve")
    public ResponseEntity<ReservationResponse> reserveTickets(
            @Valid @RequestBody BookingRequest request,
            @RequestHeader(value = "Idempotency-Key", required = false) String idempotencyKey,
            @AuthenticationPrincipal PeakPassUserPrincipal principal) {
        Long effectiveUserId = resolveAuthenticatedUserId(principal, request.userId());
        BookingRequest effectiveRequest = new BookingRequest(
                effectiveUserId, request.eventId(), request.ticketTypeId(), request.quantity());
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(redisReservationService.reserve(effectiveRequest, idempotencyKey));
    }

    @PostMapping("/confirm/{reservationId}")
    public ResponseEntity<BookingResponse> confirmReservation(
            @PathVariable String reservationId,
            @RequestBody(required = false) @Valid ReservationActionRequest body,
            @RequestParam(required = false) Long userId,
            @AuthenticationPrincipal PeakPassUserPrincipal principal) {
        Long requestedUserId = body != null && body.userId() != null ? body.userId() : userId;
        Long resolvedUserId = resolveActionUserId(principal, requestedUserId);
        return ResponseEntity.ok(redisReservationService.confirmReservation(reservationId, resolvedUserId));
    }

    @PostMapping("/cancel/{reservationId}")
    public ResponseEntity<ReservationResponse> cancelReservation(
            @PathVariable String reservationId,
            @RequestBody(required = false) @Valid ReservationActionRequest body,
            @RequestParam(required = false) Long userId,
            @AuthenticationPrincipal PeakPassUserPrincipal principal) {
        Long requestedUserId = body != null && body.userId() != null ? body.userId() : userId;
        Long resolvedUserId = resolveActionUserId(principal, requestedUserId);
        return ResponseEntity.ok(redisReservationService.cancelReservation(reservationId, resolvedUserId));
    }

    @GetMapping("/reservations/{reservationId}")
    public ResponseEntity<ReservationResponse> getReservation(
            @PathVariable String reservationId,
            @RequestParam(required = false) Long userId,
            @AuthenticationPrincipal PeakPassUserPrincipal principal) {
        Long resolvedUserId = resolveReadUserId(principal, userId);
        return ResponseEntity.ok(redisReservationService.getReservation(reservationId, resolvedUserId));
    }

    @GetMapping("/availability")
    public ResponseEntity<RedisAvailabilityResponse> getRedisAvailability(
            @RequestParam Long eventId,
            @RequestParam Long ticketTypeId) {
        return ResponseEntity.ok(redisInventorySyncService.getAvailability(eventId, ticketTypeId));
    }

    @PostMapping("/inventory/initialize")
    public ResponseEntity<RedisAvailabilityResponse> initializeRedisInventory(
            Authentication authentication,
            @RequestHeader(value = "X-Admin-Key", required = false) String adminKeyHeader,
            @Valid @RequestBody InitializeRedisInventoryRequest request) {
        verifyAdminAccess(authentication, adminKeyHeader);
        return ResponseEntity.ok(redisInventorySyncService.initializeInventory(
                request.eventId(), request.ticketTypeId(), request.forceReconcile()));
    }

    private Long resolveAuthenticatedUserId(PeakPassUserPrincipal principal, Long requestedUserId) {
        if (principal == null) {
            return requestedUserId;
        }
        if (principal.role() == UserRole.ADMIN && requestedUserId != null) {
            return requestedUserId;
        }
        if (requestedUserId != null && !principal.userId().equals(requestedUserId)) {
            throw new UnauthorizedReservationAccessException("Cannot perform booking actions for another user");
        }
        return principal.userId();
    }

    private Long resolveActionUserId(PeakPassUserPrincipal principal, Long requestedUserId) {
        if (principal != null) {
            return resolveAuthenticatedUserId(principal, requestedUserId);
        }
        if (requestedUserId != null) {
            return requestedUserId;
        }
        throw new InvalidBookingRequestException("User ID is required via request body or userId query parameter");
    }

    private Long resolveReadUserId(PeakPassUserPrincipal principal, Long requestedUserId) {
        if (principal == null) {
            return requestedUserId;
        }
        if (principal.role() == UserRole.ADMIN) {
            return requestedUserId;
        }
        if (requestedUserId != null && !principal.userId().equals(requestedUserId)) {
            throw new UnauthorizedReservationAccessException("Cannot access reservations belonging to another user");
        }
        return principal.userId();
    }

    private void verifyAdminAccess(Authentication authentication, String providedKey) {
        if (authentication != null
                && authentication.getPrincipal() instanceof PeakPassUserPrincipal principal
                && principal.role() == UserRole.ADMIN) {
            return;
        }
        String configuredKey = properties.getAdminApiKey();
        if (configuredKey == null || configuredKey.isBlank()) {
            throw new UnauthorizedReservationAccessException(
                    "Admin role or configured PEAKPASS_ADMIN_API_KEY is required");
        }
        if (providedKey == null || !MessageDigest.isEqual(
                configuredKey.getBytes(StandardCharsets.UTF_8),
                providedKey.getBytes(StandardCharsets.UTF_8))) {
            throw new UnauthorizedReservationAccessException("Invalid or missing X-Admin-Key");
        }
    }
}
