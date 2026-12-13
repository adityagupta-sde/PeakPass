package com.peakpass.service;

import com.peakpass.dto.RedisAvailabilityResponse;
import com.peakpass.entity.EventInventory;
import com.peakpass.repository.EventInventoryRepository;
import com.peakpass.repository.TicketReservationRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class RedisInventorySyncServiceTest {

    @Mock
    private EventInventoryRepository eventInventoryRepository;

    @Mock
    private TicketReservationRepository ticketReservationRepository;

    @Mock
    private RedisReservationGateway redisGateway;

    @Mock
    private ReservationExpirationService reservationExpirationService;

    @InjectMocks
    private RedisInventorySyncService syncService;

    @Test
    void initializeInventory_subtractsActiveHeldReservations() {
        EventInventory inventory = TestDataFactory.sampleInventory(10, 8);
        when(eventInventoryRepository.findWithDetailsByEventIdAndTicketTypeId(10L, 20L))
                .thenReturn(Optional.of(inventory));
        when(ticketReservationRepository.sumActiveHeldQuantity(eq(10L), eq(20L), any())).thenReturn(3L);
        when(redisGateway.initializeInventory(10L, 20L, 5L, true)).thenReturn("INITIALIZED");
        when(redisGateway.getAvailableQuantity(10L, 20L)).thenReturn(Optional.of(5L));

        RedisAvailabilityResponse response = syncService.initializeInventory(10L, 20L, true);

        verify(redisGateway).initializeInventory(10L, 20L, 5L, true);
        assertEquals(8, response.mysqlAvailableQuantity());
        assertEquals(3L, response.activeHeldQuantity());
        assertEquals(5L, response.redisAvailableQuantity());
        assertTrue(response.inSync());
    }

    @Test
    void syncOnStartup_doesNotOverwriteExistingRedisKeys() {
        EventInventory inventory = TestDataFactory.sampleInventory(10, 10);
        when(eventInventoryRepository.findAllWithDetails()).thenReturn(List.of(inventory));
        when(ticketReservationRepository.sumActiveHeldQuantity(eq(10L), eq(20L), any())).thenReturn(2L);

        syncService.syncOnStartup();

        verify(reservationExpirationService).expireOverdueReservations();
        verify(redisGateway).initializeInventory(10L, 20L, 8L, false);
    }

    @Test
    void getAvailability_detectsRedisDrift() {
        EventInventory inventory = TestDataFactory.sampleInventory(10, 5);
        when(eventInventoryRepository.findWithDetailsByEventIdAndTicketTypeId(10L, 20L))
                .thenReturn(Optional.of(inventory));
        when(ticketReservationRepository.sumActiveHeldQuantity(eq(10L), eq(20L), any())).thenReturn(1L);
        when(redisGateway.getAvailableQuantity(10L, 20L)).thenReturn(Optional.of(5L));

        RedisAvailabilityResponse response = syncService.getAvailability(10L, 20L);

        assertTrue(response.initializedInRedis());
        assertFalse(response.inSync());
    }
}
