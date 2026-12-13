package com.peakpass.service;

import com.peakpass.dto.CreateEventRequest;
import com.peakpass.dto.EventDetailsResponse;
import com.peakpass.dto.EventResponse;
import com.peakpass.entity.Event;
import com.peakpass.entity.EventInventory;
import com.peakpass.entity.TicketType;
import com.peakpass.entity.User;
import com.peakpass.enums.EventStatus;
import com.peakpass.enums.UserRole;
import com.peakpass.exception.ResourceNotFoundException;
import com.peakpass.repository.EventInventoryRepository;
import com.peakpass.repository.EventRepository;
import com.peakpass.repository.TicketTypeRepository;
import com.peakpass.security.PeakPassUserPrincipal;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class EventServiceTest {

    @Mock
    private EventRepository eventRepository;
    @Mock
    private EventInventoryRepository eventInventoryRepository;
    @Mock
    private TicketTypeRepository ticketTypeRepository;
    @Mock
    private InventoryService inventoryService;

    @InjectMocks
    private EventService eventService;

    @Test
    void createEvent_seedsDefaultCapacityFiftyForNewConcert() {
        TicketType ga = TicketType.builder().id(1L).name("General Admission").build();
        CreateEventRequest req = new CreateEventRequest(
                "Winter Rock Concert",
                "Live stadium concert",
                "Mumbai Arena",
                "Mumbai",
                LocalDateTime.of(2027, 11, 20, 19, 0),
                "Music Concerts",
                null,
                true
        );

        when(eventRepository.existsByNameIgnoreCaseAndVenueIgnoreCaseAndEventDate(any(), any(), any()))
                .thenReturn(false);
        when(eventRepository.save(any(Event.class))).thenAnswer(inv -> {
            Event e = inv.getArgument(0);
            e.setId(55L);
            return e;
        });
        when(ticketTypeRepository.findByNameIgnoreCase("General Admission")).thenReturn(Optional.of(ga));
        when(eventInventoryRepository.findByEventIdAndTicketTypeId(55L, 1L)).thenReturn(Optional.empty());
        when(eventInventoryRepository.save(any(EventInventory.class))).thenAnswer(inv -> inv.getArgument(0));

        EventResponse response = eventService.createEvent(req);

        ArgumentCaptor<EventInventory> captor = ArgumentCaptor.forClass(EventInventory.class);
        verify(eventInventoryRepository).save(captor.capture());
        assertEquals(50, captor.getValue().getTotalQuantity());
        assertEquals(50, captor.getValue().getAvailableQuantity());
        assertEquals(new BigDecimal("499.00"), response.startingPrice());
    }

    @Test
    void createEvent_doesNotAutoSeedNonConcertEvent() {
        CreateEventRequest req = new CreateEventRequest(
                "Stand-up Comedy Special",
                "Comedy evening",
                "Mumbai Club",
                "Mumbai",
                LocalDateTime.of(2027, 11, 21, 20, 0),
                "Comedy Shows",
                null,
                false
        );

        when(eventRepository.existsByNameIgnoreCaseAndVenueIgnoreCaseAndEventDate(any(), any(), any()))
                .thenReturn(false);
        when(eventRepository.save(any(Event.class))).thenAnswer(inv -> {
            Event e = inv.getArgument(0);
            e.setId(56L);
            return e;
        });

        EventResponse response = eventService.createEvent(req);

        assertNull(response.startingPrice());
        verify(eventInventoryRepository, never()).save(any());
    }

    @Test
    void getAllEvents_queriesOnlyPublishedActiveEvents() {
        Event active = TestDataFactory.sampleActiveEvent();
        EventInventory inv = TestDataFactory.sampleInventory(10, 4);
        when(eventInventoryRepository.findAllWithDetails()).thenReturn(List.of(inv));
        when(eventRepository.findByStatusOrderByEventDateAsc(EventStatus.ACTIVE)).thenReturn(List.of(active));

        List<EventResponse> results = eventService.getAllEvents();

        assertEquals(1, results.size());
        assertEquals(10, results.getFirst().totalCapacity());
        assertEquals(4, results.getFirst().availableTickets());
        assertEquals("BOOKING OPEN", results.getFirst().primaryTag());
        assertEquals("ONLY 4 LEFT", results.getFirst().urgencyTag());
    }

    @Test
    void getAllEvents_computesComingSoonFastSellingSoldOutAndPastTags() {
        Event comingSoon = TestDataFactory.sampleComingSoonEvent();
        EventInventory invComing = TestDataFactory.sampleInventory(50, 50);
        invComing.setEvent(comingSoon);

        Event fastSelling = TestDataFactory.sampleActiveEvent();
        fastSelling.setId(13L);
        EventInventory invFast = TestDataFactory.sampleInventory(100, 30);
        invFast.setEvent(fastSelling);

        Event soldOut = TestDataFactory.sampleActiveEvent();
        soldOut.setId(14L);
        EventInventory invSold = TestDataFactory.sampleInventory(40, 0);
        invSold.setEvent(soldOut);

        Event past = TestDataFactory.samplePastEvent();
        EventInventory invPast = TestDataFactory.sampleInventory(20, 5);
        invPast.setEvent(past);

        when(eventInventoryRepository.findAllWithDetails())
                .thenReturn(List.of(invComing, invFast, invSold, invPast));
        when(eventRepository.findByStatusOrderByEventDateAsc(EventStatus.ACTIVE))
                .thenReturn(List.of(comingSoon, fastSelling, soldOut, past));

        List<EventResponse> results = eventService.getAllEvents();

        assertEquals(4, results.size());
        assertEquals("COMING SOON", results.get(0).primaryTag());
        assertEquals(false, results.get(0).bookable());
        assertEquals("FAST SELLING", results.get(1).urgencyTag());
        assertEquals(true, results.get(1).bookable());
        assertEquals("SOLD OUT", results.get(2).primaryTag());
        assertEquals(false, results.get(2).bookable());
        assertEquals("PAST EVENT", results.get(3).primaryTag());
        assertEquals(false, results.get(3).bookable());
    }

    @Test
    void getEventDetails_hidesDraftEventFromCustomersButAllowsOwnerHost() {
        User host = User.builder().id(30L).fullName("Host").email("h@x.com").role(UserRole.HOST).build();
        Event draft = TestDataFactory.sampleActiveEvent();
        draft.setStatus(EventStatus.DRAFT);
        draft.setHost(host);

        when(eventRepository.findWithHostById(10L)).thenReturn(Optional.of(draft));
        when(eventInventoryRepository.findAllByEventIdWithDetails(10L)).thenReturn(List.of());

        PeakPassUserPrincipal customer = new PeakPassUserPrincipal(99L, "c@x.com", "Customer", UserRole.USER);
        PeakPassUserPrincipal ownerHost = new PeakPassUserPrincipal(30L, "h@x.com", "Host", UserRole.HOST);

        assertThrows(ResourceNotFoundException.class, () -> eventService.getEventDetails(10L, customer));
        EventDetailsResponse ownerView = eventService.getEventDetails(10L, ownerHost);
        assertEquals(EventStatus.DRAFT, ownerView.status());
    }

    @Test
    void getEventDetails_capsRedisLiveAvailabilityByMysqlAvailable() {
        RedisReservationGateway redisGateway = org.mockito.Mockito.mock(RedisReservationGateway.class);
        ReflectionTestUtils.setField(eventService, "redisGateway", redisGateway);

        Event active = TestDataFactory.sampleActiveEvent();
        EventInventory inv = TestDataFactory.sampleInventory(20, 18);
        when(eventRepository.findWithHostById(10L)).thenReturn(Optional.of(active));
        when(eventInventoryRepository.findAllByEventIdWithDetails(10L)).thenReturn(List.of(inv));
        when(redisGateway.getAvailableQuantity(10L, 20L)).thenReturn(Optional.of(19L));

        EventDetailsResponse details = eventService.getEventDetails(10L, null);

        assertEquals(18, details.availableTickets());
        assertEquals(18, details.inventories().getFirst().availableQuantity());
        assertEquals(2, details.inventories().getFirst().soldQuantity());
        assertEquals(0, details.inventories().getFirst().heldQuantity());
        assertEquals(true, details.bookable());
    }

    @Test
    void getEventDetails_exposesConfirmedSoldAndActiveHeldSeparately() {
        RedisReservationGateway redisGateway = org.mockito.Mockito.mock(RedisReservationGateway.class);
        com.peakpass.repository.TicketReservationRepository reservationRepo =
                org.mockito.Mockito.mock(com.peakpass.repository.TicketReservationRepository.class);
        ReflectionTestUtils.setField(eventService, "redisGateway", redisGateway);
        ReflectionTestUtils.setField(eventService, "ticketReservationRepository", reservationRepo);

        Event active = TestDataFactory.sampleActiveEvent();
        EventInventory inv = TestDataFactory.sampleInventory(10, 5);
        when(eventRepository.findWithHostById(10L)).thenReturn(Optional.of(active));
        when(eventInventoryRepository.findAllByEventIdWithDetails(10L)).thenReturn(List.of(inv));
        when(reservationRepo.sumActiveHeldQuantity(org.mockito.ArgumentMatchers.eq(10L),
                org.mockito.ArgumentMatchers.eq(20L), any())).thenReturn(2L);
        when(redisGateway.getAvailableQuantity(10L, 20L)).thenReturn(Optional.of(3L));

        EventDetailsResponse details = eventService.getEventDetails(10L, null);

        assertEquals(10, details.totalCapacity());
        assertEquals(3, details.availableTickets());
        assertEquals(5, details.inventories().getFirst().soldQuantity());
        assertEquals(2, details.inventories().getFirst().heldQuantity());
        assertEquals(3, details.inventories().getFirst().availableQuantity());
    }
}
