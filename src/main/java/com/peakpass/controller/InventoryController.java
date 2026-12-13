package com.peakpass.controller;

import com.peakpass.dto.AddInventoryRequest;
import com.peakpass.dto.InventoryAvailabilityResponse;
import com.peakpass.service.InventoryService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/inventories")
@RequiredArgsConstructor
public class InventoryController {

    private final InventoryService inventoryService;

    @PostMapping
    public ResponseEntity<InventoryAvailabilityResponse> addInventory(
            @Valid @RequestBody AddInventoryRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(inventoryService.addInventory(request));
    }

    @GetMapping("/availability")
    public ResponseEntity<InventoryAvailabilityResponse> checkAvailability(
            @RequestParam Long eventId,
            @RequestParam Long ticketTypeId) {
        return ResponseEntity.ok(inventoryService.getAvailability(eventId, ticketTypeId));
    }
}
