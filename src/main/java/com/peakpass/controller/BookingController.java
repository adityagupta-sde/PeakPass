package com.peakpass.controller;

import com.peakpass.dto.BookingResponse;
import com.peakpass.dto.TicketVerificationRequest;
import com.peakpass.dto.TicketVerificationResponse;
import com.peakpass.enums.UserRole;
import com.peakpass.security.PeakPassUserPrincipal;
import com.peakpass.service.BookingQueryService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/bookings")
@RequiredArgsConstructor
public class BookingController {

    private final BookingQueryService bookingQueryService;

    @GetMapping("/{bookingId}")
    public ResponseEntity<BookingResponse> getBookingDetails(
            @PathVariable Long bookingId,
            @AuthenticationPrincipal PeakPassUserPrincipal principal) {
        return ResponseEntity.ok(bookingQueryService.getBookingByIdForPrincipal(bookingId, principal));
    }

    @GetMapping("/history")
    public ResponseEntity<List<BookingResponse>> getBookingHistory(
            @RequestParam(required = false) Long userId,
            @RequestParam(required = false) Long eventId,
            @AuthenticationPrincipal PeakPassUserPrincipal principal) {
        return ResponseEntity.ok(bookingQueryService.getBookingHistoryForPrincipal(userId, eventId, principal));
    }

    @GetMapping("/my")
    public ResponseEntity<List<BookingResponse>> getMyBookings(
            @AuthenticationPrincipal PeakPassUserPrincipal principal) {
        return ResponseEntity.ok(bookingQueryService.getBookingHistory(principal.userId(), null));
    }

    @PostMapping("/{bookingId}/cancel")
    public ResponseEntity<BookingResponse> cancelConfirmedBooking(
            @PathVariable Long bookingId,
            @AuthenticationPrincipal PeakPassUserPrincipal principal) {
        boolean isAdmin = principal.role() == UserRole.ADMIN;
        return ResponseEntity.ok(bookingQueryService.cancelConfirmedBooking(
                bookingId, principal.userId(), isAdmin));
    }

    @PostMapping("/verify-entry")
    public ResponseEntity<TicketVerificationResponse> verifyTicketEntry(
            @Valid @RequestBody TicketVerificationRequest request,
            @AuthenticationPrincipal PeakPassUserPrincipal principal) {
        return ResponseEntity.ok(bookingQueryService.verifyAndCheckInTicket(request.token(), principal));
    }
}
