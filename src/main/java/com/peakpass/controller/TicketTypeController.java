package com.peakpass.controller;

import com.peakpass.dto.CreateTicketTypeRequest;
import com.peakpass.dto.TicketTypeResponse;
import com.peakpass.service.TicketTypeService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/ticket-types")
@RequiredArgsConstructor
public class TicketTypeController {

    private final TicketTypeService ticketTypeService;

    @PostMapping
    public ResponseEntity<TicketTypeResponse> createTicketType(
            @Valid @RequestBody CreateTicketTypeRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(ticketTypeService.createTicketType(request));
    }

    @GetMapping
    public ResponseEntity<List<TicketTypeResponse>> getAllTicketTypes() {
        return ResponseEntity.ok(ticketTypeService.getAllTicketTypes());
    }
}
