package com.peakpass.controller;

import com.peakpass.dto.AdminBookingDetailResponse;
import com.peakpass.dto.HostDashboardResponse;
import com.peakpass.dto.HostEventSummaryResponse;
import com.peakpass.dto.InventoryAvailabilityResponse;
import com.peakpass.dto.UpsertHostEventRequest;
import com.peakpass.dto.UpsertHostTicketTierRequest;
import com.peakpass.security.PeakPassUserPrincipal;
import com.peakpass.service.HostEventService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/host")
@RequiredArgsConstructor
public class HostController {

    private final HostEventService hostEventService;

    @GetMapping("/dashboard")
    public ResponseEntity<HostDashboardResponse> getDashboard(
            @AuthenticationPrincipal PeakPassUserPrincipal principal) {
        return ResponseEntity.ok(hostEventService.getDashboard(principal.userId()));
    }

    @GetMapping("/events")
    public ResponseEntity<List<HostEventSummaryResponse>> getMyEvents(
            @AuthenticationPrincipal PeakPassUserPrincipal principal) {
        return ResponseEntity.ok(hostEventService.getDashboard(principal.userId()).events());
    }

    @GetMapping("/events/{eventId}")
    public ResponseEntity<HostEventSummaryResponse> getMyEventDetails(
            @AuthenticationPrincipal PeakPassUserPrincipal principal,
            @PathVariable Long eventId) {
        return ResponseEntity.ok(hostEventService.getOwnedEvent(principal.userId(), eventId));
    }

    @PostMapping("/events")
    public ResponseEntity<HostEventSummaryResponse> createEvent(
            @AuthenticationPrincipal PeakPassUserPrincipal principal,
            @Valid @RequestBody UpsertHostEventRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(hostEventService.createEvent(principal.userId(), request));
    }

    @PutMapping("/events/{eventId}")
    public ResponseEntity<HostEventSummaryResponse> updateEvent(
            @AuthenticationPrincipal PeakPassUserPrincipal principal,
            @PathVariable Long eventId,
            @Valid @RequestBody UpsertHostEventRequest request) {
        return ResponseEntity.ok(hostEventService.updateEvent(principal.userId(), eventId, request));
    }

    @PostMapping("/events/{eventId}/submit")
    public ResponseEntity<HostEventSummaryResponse> submitForApproval(
            @AuthenticationPrincipal PeakPassUserPrincipal principal,
            @PathVariable Long eventId) {
        return ResponseEntity.ok(hostEventService.submitForApproval(principal.userId(), eventId));
    }

    @PostMapping("/events/{eventId}/ticket-tiers")
    public ResponseEntity<InventoryAvailabilityResponse> upsertTicketTier(
            @AuthenticationPrincipal PeakPassUserPrincipal principal,
            @PathVariable Long eventId,
            @Valid @RequestBody UpsertHostTicketTierRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(hostEventService.upsertTicketTier(principal.userId(), eventId, request));
    }

    @PostMapping("/events/{eventId}/cancel")
    public ResponseEntity<HostEventSummaryResponse> cancelEvent(
            @AuthenticationPrincipal PeakPassUserPrincipal principal,
            @PathVariable Long eventId) {
        return ResponseEntity.ok(hostEventService.cancelEvent(principal.userId(), eventId));
    }

    @GetMapping("/bookings")
    public ResponseEntity<List<AdminBookingDetailResponse>> getHostBookings(
            @AuthenticationPrincipal PeakPassUserPrincipal principal,
            @RequestParam(required = false) Long eventId) {
        return ResponseEntity.ok(hostEventService.getBookingsForHost(principal.userId(), eventId));
    }
}
