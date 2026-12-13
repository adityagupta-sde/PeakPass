package com.peakpass.service;

import com.peakpass.dto.AddInventoryRequest;
import com.peakpass.dto.InventoryAvailabilityResponse;
import com.peakpass.entity.Event;
import com.peakpass.entity.EventInventory;
import com.peakpass.entity.TicketType;
import com.peakpass.exception.InvalidBookingRequestException;
import com.peakpass.exception.ResourceNotFoundException;
import com.peakpass.repository.EventInventoryRepository;
import com.peakpass.repository.EventRepository;
import com.peakpass.repository.TicketReservationRepository;
import com.peakpass.repository.TicketTypeRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class InventoryServiceTest {

    @Mock
    private EventInventoryRepository eventInventoryRepository;

    @Mock
    private EventRepository eventRepository;

    @Mock
    private TicketTypeRepository ticketTypeRepository;

    @InjectMocks
    private InventoryService inventoryService;

    @Test
    void addInventory_createsNewInventoryWhenAbsent() {
        Event event = TestDataFactory.sampleActiveEvent();
        TicketType ticketType = TestDataFactory.sampleTicketType();
        AddInventoryRequest request = new AddInventoryRequest(10L, 20L, new BigDecimal("150.00"), 100);

        when(eventRepository.findById(10L)).thenReturn(Optional.of(event));
        when(ticketTypeRepository.findById(20L)).thenReturn(Optional.of(ticketType));
        when(eventInventoryRepository.findByEventIdAndTicketTypeId(10L, 20L)).thenReturn(Optional.empty());
        when(eventInventoryRepository.save(any(EventInventory.class))).thenAnswer(invocation -> {
            EventInventory saved = invocation.getArgument(0);
            saved.setId(100L);
            return saved;
        });

        InventoryAvailabilityResponse response = inventoryService.addInventory(request);

        ArgumentCaptor<EventInventory> captor = ArgumentCaptor.forClass(EventInventory.class);
        verify(eventInventoryRepository).save(captor.capture());
        assertEquals(100, captor.getValue().getTotalQuantity());
        assertEquals(100, captor.getValue().getAvailableQuantity());
        assertEquals(100L, response.inventoryId());
        assertEquals(100, response.availableQuantity());
        assertEquals(0, response.soldQuantity());
        assertTrue(response.inStock());
    }

    @Test
    void addInventory_replenishesExistingInventory() {
        Event event = TestDataFactory.sampleActiveEvent();
        TicketType ticketType = TestDataFactory.sampleTicketType();
        EventInventory existing = TestDataFactory.sampleInventory(50, 12);
        AddInventoryRequest request = new AddInventoryRequest(10L, 20L, new BigDecimal("175.00"), 30);

        when(eventRepository.findById(10L)).thenReturn(Optional.of(event));
        when(ticketTypeRepository.findById(20L)).thenReturn(Optional.of(ticketType));
        when(eventInventoryRepository.findByEventIdAndTicketTypeId(10L, 20L))
                .thenReturn(Optional.of(existing));
        when(eventInventoryRepository.save(existing)).thenReturn(existing);

        InventoryAvailabilityResponse response = inventoryService.addInventory(request);

        assertEquals(80, response.totalQuantity());
        assertEquals(42, response.availableQuantity());
        assertEquals(38, response.soldQuantity());
        assertEquals(new BigDecimal("175.00"), response.price());
    }

    @Test
    void addInventory_rejectsNonPositiveQuantity() {
        AddInventoryRequest request = new AddInventoryRequest(10L, 20L, new BigDecimal("150.00"), 0);

        assertThrows(InvalidBookingRequestException.class, () -> inventoryService.addInventory(request));
        verifyNoInteractions(eventRepository, ticketTypeRepository, eventInventoryRepository);
    }

    @Test
    void getAvailability_returnsInStockFalseWhenZeroAvailable() {
        EventInventory soldOut = TestDataFactory.sampleInventory(50, 0);
        when(eventInventoryRepository.findWithDetailsByEventIdAndTicketTypeId(10L, 20L))
                .thenReturn(Optional.of(soldOut));

        InventoryAvailabilityResponse response = inventoryService.getAvailability(10L, 20L);

        assertEquals(50, response.soldQuantity());
        assertEquals(0, response.availableQuantity());
        assertFalse(response.inStock());
    }

    @Test
    void getAvailabilityForEvent_throwsWhenEventMissing() {
        when(eventRepository.findById(999L)).thenReturn(Optional.empty());

        assertThrows(ResourceNotFoundException.class, () -> inventoryService.getAvailabilityForEvent(999L));
        verify(eventInventoryRepository, org.mockito.Mockito.never()).findAllByEventIdWithDetails(999L);
    }

    @Test
    void getAvailabilityForEvent_returnsAllTicketInventories() {
        Event active = TestDataFactory.sampleActiveEvent();
        EventInventory inv = TestDataFactory.sampleInventory(40, 25);
        when(eventRepository.findById(10L)).thenReturn(Optional.of(active));
        when(eventInventoryRepository.findAllByEventIdWithDetails(10L)).thenReturn(List.of(inv));

        List<InventoryAvailabilityResponse> responses = inventoryService.getAvailabilityForEvent(10L);

        assertEquals(1, responses.size());
        assertEquals(25, responses.getFirst().availableQuantity());
    }

    @Test
    void addInventory_defaultsQuantityToFiftyForConcertWhenQuantityOmitted() {
        Event concert = TestDataFactory.sampleActiveEvent();
        concert.setName("Monsoon Live Concert");
        concert.setCategory("Music Concerts");
        TicketType ticketType = TestDataFactory.sampleTicketType();
        AddInventoryRequest request = new AddInventoryRequest(10L, 20L, new BigDecimal("499.00"), null);

        when(eventRepository.findById(10L)).thenReturn(Optional.of(concert));
        when(ticketTypeRepository.findById(20L)).thenReturn(Optional.of(ticketType));
        when(eventInventoryRepository.findByEventIdAndTicketTypeId(10L, 20L)).thenReturn(Optional.empty());
        when(eventInventoryRepository.save(any(EventInventory.class))).thenAnswer(inv -> {
            EventInventory saved = inv.getArgument(0);
            saved.setId(200L);
            return saved;
        });

        InventoryAvailabilityResponse response = inventoryService.addInventory(request);

        assertEquals(50, response.totalQuantity());
        assertEquals(50, response.availableQuantity());
    }

    @Test
    void addInventory_rejectsNullQuantityForNonConcertEvent() {
        Event nonConcert = TestDataFactory.sampleActiveEvent();
        nonConcert.setName("Stand-up Comedy Night");
        nonConcert.setCategory("Comedy Shows");
        AddInventoryRequest request = new AddInventoryRequest(10L, 20L, new BigDecimal("499.00"), null);

        when(eventRepository.findById(10L)).thenReturn(Optional.of(nonConcert));

        assertThrows(InvalidBookingRequestException.class, () -> inventoryService.addInventory(request));
        verifyNoInteractions(ticketTypeRepository, eventInventoryRepository);
    }

    @Test
    void getAvailability_subtractsActiveHeldAndCapsRedisByMysqlAvailable() {
        RedisReservationGateway redisGateway = org.mockito.Mockito.mock(RedisReservationGateway.class);
        TicketReservationRepository reservationRepo = org.mockito.Mockito.mock(TicketReservationRepository.class);
        ReflectionTestUtils.setField(inventoryService, "redisGateway", redisGateway);
        ReflectionTestUtils.setField(inventoryService, "ticketReservationRepository", reservationRepo);

        EventInventory inventory = TestDataFactory.sampleInventory(20, 18);
        when(eventInventoryRepository.findWithDetailsByEventIdAndTicketTypeId(10L, 20L))
                .thenReturn(Optional.of(inventory));
        when(redisGateway.getAvailableQuantity(10L, 20L)).thenReturn(Optional.of(19L));

        InventoryAvailabilityResponse cappedByMysql = inventoryService.getAvailability(10L, 20L);
        assertEquals(18, cappedByMysql.availableQuantity());
        assertEquals(2, cappedByMysql.soldQuantity());
        assertTrue(cappedByMysql.inStock());

        when(redisGateway.getAvailableQuantity(10L, 20L)).thenReturn(Optional.empty());
        when(reservationRepo.sumActiveHeldQuantity(org.mockito.ArgumentMatchers.eq(10L),
                org.mockito.ArgumentMatchers.eq(20L), any())).thenReturn(2L);

        InventoryAvailabilityResponse fallbackWithHolds = inventoryService.getAvailability(10L, 20L);
        assertEquals(16, fallbackWithHolds.availableQuantity());
        assertEquals(2, fallbackWithHolds.soldQuantity());
        assertEquals(2, fallbackWithHolds.heldQuantity());
    }

    @Test
    void getAvailability_distinguishesSoldHeldAndAvailableAcrossScenarios() {
        RedisReservationGateway redisGateway = org.mockito.Mockito.mock(RedisReservationGateway.class);
        TicketReservationRepository reservationRepo = org.mockito.Mockito.mock(TicketReservationRepository.class);
        ReflectionTestUtils.setField(inventoryService, "redisGateway", redisGateway);
        ReflectionTestUtils.setField(inventoryService, "ticketReservationRepository", reservationRepo);

        // Scenario A: Total 4, Sold 0, Held 3, Available 1
        EventInventory scenA = TestDataFactory.sampleInventory(4, 4);
        when(eventInventoryRepository.findWithDetailsByEventIdAndTicketTypeId(10L, 20L))
                .thenReturn(Optional.of(scenA));
        when(reservationRepo.sumActiveHeldQuantity(org.mockito.ArgumentMatchers.eq(10L),
                org.mockito.ArgumentMatchers.eq(20L), any())).thenReturn(3L);
        when(redisGateway.getAvailableQuantity(10L, 20L)).thenReturn(Optional.of(1L));

        InventoryAvailabilityResponse respA = inventoryService.getAvailability(10L, 20L);
        assertEquals(4, respA.totalQuantity());
        assertEquals(0, respA.soldQuantity());
        assertEquals(3, respA.heldQuantity());
        assertEquals(1, respA.availableQuantity());
        assertTrue(respA.inStock());

        // Scenario B: Total 4, Sold 2, Held 0, Available 2
        EventInventory scenB = TestDataFactory.sampleInventory(4, 2);
        when(eventInventoryRepository.findWithDetailsByEventIdAndTicketTypeId(10L, 20L))
                .thenReturn(Optional.of(scenB));
        when(reservationRepo.sumActiveHeldQuantity(org.mockito.ArgumentMatchers.eq(10L),
                org.mockito.ArgumentMatchers.eq(20L), any())).thenReturn(0L);
        when(redisGateway.getAvailableQuantity(10L, 20L)).thenReturn(Optional.of(2L));

        InventoryAvailabilityResponse respB = inventoryService.getAvailability(10L, 20L);
        assertEquals(4, respB.totalQuantity());
        assertEquals(2, respB.soldQuantity());
        assertEquals(0, respB.heldQuantity());
        assertEquals(2, respB.availableQuantity());

        // Scenario C: Total 10, Sold 5, Held 2, Available 3
        EventInventory scenC = TestDataFactory.sampleInventory(10, 5);
        when(eventInventoryRepository.findWithDetailsByEventIdAndTicketTypeId(10L, 20L))
                .thenReturn(Optional.of(scenC));
        when(reservationRepo.sumActiveHeldQuantity(org.mockito.ArgumentMatchers.eq(10L),
                org.mockito.ArgumentMatchers.eq(20L), any())).thenReturn(2L);
        when(redisGateway.getAvailableQuantity(10L, 20L)).thenReturn(Optional.of(3L));

        InventoryAvailabilityResponse respC = inventoryService.getAvailability(10L, 20L);
        assertEquals(10, respC.totalQuantity());
        assertEquals(5, respC.soldQuantity());
        assertEquals(2, respC.heldQuantity());
        assertEquals(3, respC.availableQuantity());
    }
}
