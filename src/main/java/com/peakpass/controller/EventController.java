package com.peakpass.controller;

import com.peakpass.dto.CreateEventRequest;
import com.peakpass.dto.EventDetailsResponse;
import com.peakpass.dto.EventResponse;
import com.peakpass.dto.InventoryAvailabilityResponse;
import com.peakpass.security.PeakPassUserPrincipal;
import com.peakpass.service.EventService;
import com.peakpass.service.InventoryService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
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
@RequestMapping("/api/events")
@RequiredArgsConstructor
public class EventController {

    private final EventService eventService;
    private final InventoryService inventoryService;

    @PostMapping
    public ResponseEntity<EventResponse> createEvent(@Valid @RequestBody CreateEventRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(eventService.createEvent(request));
    }

    @GetMapping
    public ResponseEntity<List<EventResponse>> getAllEvents(
            @RequestParam(required = false) String search,
            @RequestParam(required = false) String category) {
        return ResponseEntity.ok(eventService.getAllEvents(search, category));
    }

    @GetMapping("/{eventId}")
    public ResponseEntity<EventDetailsResponse> getEventDetails(
            @PathVariable Long eventId,
            @AuthenticationPrincipal PeakPassUserPrincipal principal) {
        return ResponseEntity.ok(eventService.getEventDetails(eventId, principal));
    }

    @GetMapping("/{eventId}/availability")
    public ResponseEntity<List<InventoryAvailabilityResponse>> getEventAvailability(@PathVariable Long eventId) {
        return ResponseEntity.ok(inventoryService.getAvailabilityForEvent(eventId));
    }

    @GetMapping("/{eventId}/ticket-types/{ticketTypeId}/availability")
    public ResponseEntity<InventoryAvailabilityResponse> getTicketTypeAvailability(
            @PathVariable Long eventId,
            @PathVariable Long ticketTypeId) {
        return ResponseEntity.ok(inventoryService.getAvailability(eventId, ticketTypeId));
    }
}
