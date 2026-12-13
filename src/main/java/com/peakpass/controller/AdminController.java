package com.peakpass.controller;

import com.peakpass.dto.AdminBookingDetailResponse;
import com.peakpass.dto.AdminEventResponse;
import com.peakpass.dto.AdminOverviewResponse;
import com.peakpass.dto.AdminPaymentResponse;
import com.peakpass.dto.BookingResponse;
import com.peakpass.dto.HostApplicationResponse;
import com.peakpass.dto.RejectionReasonRequest;
import com.peakpass.dto.ReservationResponse;
import com.peakpass.dto.TicketTypeResponse;
import com.peakpass.dto.UpdateBooleanRequest;
import com.peakpass.dto.UpsertAdminEventRequest;
import com.peakpass.dto.UserResponse;
import com.peakpass.enums.BookingStatus;
import com.peakpass.enums.HostApplicationStatus;
import com.peakpass.enums.PaymentStatus;
import com.peakpass.enums.UserRole;
import com.peakpass.repository.TicketReservationRepository;
import com.peakpass.security.PeakPassUserPrincipal;
import com.peakpass.service.AdminManagementService;
import com.peakpass.service.BookingQueryService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/admin")
@RequiredArgsConstructor
public class AdminController {

    private final BookingQueryService bookingQueryService;
    private final TicketReservationRepository ticketReservationRepository;
    private final AdminManagementService adminManagementService;

    @GetMapping("/overview")
    public ResponseEntity<AdminOverviewResponse> getOverview() {
        return ResponseEntity.ok(adminManagementService.getOverview());
    }

    @GetMapping("/users")
    public ResponseEntity<List<UserResponse>> getUsers(@RequestParam(required = false) UserRole role) {
        return ResponseEntity.ok(adminManagementService.getUsers(role));
    }

    @PatchMapping("/users/{userId}/status")
    public ResponseEntity<UserResponse> updateUserStatus(
            @AuthenticationPrincipal PeakPassUserPrincipal principal,
            @PathVariable Long userId,
            @Valid @RequestBody UpdateBooleanRequest request) {
        return ResponseEntity.ok(adminManagementService.updateUserActive(
                principal.userId(), userId, request.value()));
    }

    @GetMapping("/host-applications")
    public ResponseEntity<List<HostApplicationResponse>> getHostProfiles(
            @RequestParam(required = false) HostApplicationStatus status) {
        return ResponseEntity.ok(adminManagementService.getHostProfiles(status));
    }

    @GetMapping("/host-applications/pending-count")
    public ResponseEntity<Map<String, Long>> getPendingHostApplicationCount() {
        return ResponseEntity.ok(Map.of("pendingCount", adminManagementService.getPendingHostApplicationCount()));
    }

    @PostMapping("/host-applications/{applicationId}/approve")
    public ResponseEntity<HostApplicationResponse> approveHostApplication(
            @AuthenticationPrincipal PeakPassUserPrincipal principal,
            @PathVariable Long applicationId) {
        return ResponseEntity.ok(adminManagementService.approveHostApplication(principal.userId(), applicationId));
    }

    @PostMapping("/host-applications/{applicationId}/reject")
    public ResponseEntity<HostApplicationResponse> rejectHostApplication(
            @AuthenticationPrincipal PeakPassUserPrincipal principal,
            @PathVariable Long applicationId,
            @Valid @RequestBody RejectionReasonRequest request) {
        return ResponseEntity.ok(adminManagementService.rejectHostApplication(
                principal.userId(), applicationId, request.reason()));
    }

    @GetMapping("/events")
    public ResponseEntity<List<AdminEventResponse>> getAllEvents() {
        return ResponseEntity.ok(adminManagementService.getAllEvents());
    }

    @PutMapping("/events/{eventId}")
    public ResponseEntity<AdminEventResponse> editEvent(
            @PathVariable Long eventId,
            @Valid @RequestBody UpsertAdminEventRequest request) {
        return ResponseEntity.ok(adminManagementService.editEvent(eventId, request));
    }

    @DeleteMapping("/events/{eventId}")
    public ResponseEntity<Void> removeEvent(@PathVariable Long eventId) {
        adminManagementService.removeEvent(eventId);
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/events/{eventId}/approve")
    public ResponseEntity<AdminEventResponse> approveEvent(
            @AuthenticationPrincipal PeakPassUserPrincipal principal,
            @PathVariable Long eventId) {
        return ResponseEntity.ok(adminManagementService.approveAndPublishEvent(principal.userId(), eventId));
    }

    @PostMapping("/events/{eventId}/publish")
    public ResponseEntity<AdminEventResponse> publishEvent(
            @AuthenticationPrincipal PeakPassUserPrincipal principal,
            @PathVariable Long eventId) {
        return ResponseEntity.ok(adminManagementService.approveAndPublishEvent(principal.userId(), eventId));
    }

    @PostMapping("/events/{eventId}/unpublish")
    public ResponseEntity<AdminEventResponse> unpublishEvent(
            @AuthenticationPrincipal PeakPassUserPrincipal principal,
            @PathVariable Long eventId) {
        return ResponseEntity.ok(adminManagementService.unpublishEvent(principal.userId(), eventId));
    }

    @PostMapping("/events/{eventId}/reject")
    public ResponseEntity<AdminEventResponse> rejectEvent(
            @AuthenticationPrincipal PeakPassUserPrincipal principal,
            @PathVariable Long eventId,
            @Valid @RequestBody RejectionReasonRequest request) {
        return ResponseEntity.ok(adminManagementService.rejectEvent(
                principal.userId(), eventId, request.reason()));
    }

    @PatchMapping("/events/{eventId}/featured")
    public ResponseEntity<AdminEventResponse> setFeatured(
            @PathVariable Long eventId,
            @Valid @RequestBody UpdateBooleanRequest request) {
        return ResponseEntity.ok(adminManagementService.setEventFeatured(eventId, request.value()));
    }

    @GetMapping("/ticket-types")
    public ResponseEntity<List<TicketTypeResponse>> getAllTicketTypes() {
        return ResponseEntity.ok(adminManagementService.getAllTicketTypesForAdmin());
    }

    @PatchMapping("/ticket-types/{ticketTypeId}/status")
    public ResponseEntity<TicketTypeResponse> setTicketTypeActive(
            @PathVariable Long ticketTypeId,
            @Valid @RequestBody UpdateBooleanRequest request) {
        return ResponseEntity.ok(adminManagementService.setTicketTypeActive(ticketTypeId, request.value()));
    }

    @GetMapping("/bookings")
    public ResponseEntity<List<BookingResponse>> getAllBookings() {
        return ResponseEntity.ok(bookingQueryService.getBookingHistory(null, null));
    }

    @GetMapping("/bookings/detailed")
    public ResponseEntity<List<AdminBookingDetailResponse>> getDetailedBookings(
            @RequestParam(required = false) String search,
            @RequestParam(required = false) BookingStatus status,
            @RequestParam(required = false) Long eventId) {
        return ResponseEntity.ok(adminManagementService.getDetailedBookings(search, status, eventId));
    }

    @GetMapping("/payments")
    public ResponseEntity<List<AdminPaymentResponse>> getPayments(
            @RequestParam(required = false) PaymentStatus status) {
        return ResponseEntity.ok(adminManagementService.getPayments(status));
    }

    @GetMapping("/reservations")
    public ResponseEntity<List<ReservationResponse>> getAllReservations() {
        List<ReservationResponse> reservations = ticketReservationRepository
                .findAllWithDetailsOrderByCreatedAtDesc()
                .stream()
                .map(r -> new ReservationResponse(
                        r.getReservationId(),
                        r.getUser().getId(),
                        r.getEvent().getId(),
                        r.getTicketType().getId(),
                        r.getQuantity(),
                        r.getUnitPrice(),
                        r.getTotalAmount(),
                        r.getStatus(),
                        r.getCreatedAt(),
                        r.getExpiresAt(),
                        r.getBooking() != null ? r.getBooking().getId() : null,
                        r.getBooking() != null ? r.getBooking().getBookingReference() : null
                ))
                .toList();
        return ResponseEntity.ok(reservations);
    }
}
