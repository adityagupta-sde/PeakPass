package com.peakpass.service;

import com.peakpass.dto.HostDashboardResponse;
import com.peakpass.dto.HostEventSummaryResponse;
import com.peakpass.dto.HostTicketTierInput;
import com.peakpass.dto.InventoryAvailabilityResponse;
import com.peakpass.dto.UpsertHostEventRequest;
import com.peakpass.entity.Booking;
import com.peakpass.entity.Event;
import com.peakpass.entity.EventInventory;
import com.peakpass.entity.Payment;
import com.peakpass.entity.TicketType;
import com.peakpass.entity.User;
import com.peakpass.enums.BookingStatus;
import com.peakpass.enums.EventStatus;
import com.peakpass.enums.PaymentStatus;
import com.peakpass.enums.UserRole;
import com.peakpass.exception.InvalidBookingRequestException;
import com.peakpass.exception.UnauthorizedReservationAccessException;
import com.peakpass.repository.BookingRepository;
import com.peakpass.repository.EventInventoryRepository;
import com.peakpass.repository.EventRepository;
import com.peakpass.repository.PaymentRepository;
import com.peakpass.repository.TicketReservationRepository;
import com.peakpass.repository.TicketTypeRepository;
import com.peakpass.repository.UserRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class HostEventServiceTest {

    @Mock
    private EventRepository eventRepository;
    @Mock
    private EventInventoryRepository eventInventoryRepository;
    @Mock
    private TicketTypeRepository ticketTypeRepository;
    @Mock
    private BookingRepository bookingRepository;
    @Mock
    private PaymentRepository paymentRepository;
    @Mock
    private TicketReservationRepository ticketReservationRepository;
    @Mock
    private UserRepository userRepository;
    @Mock
    private InventoryService inventoryService;

    @InjectMocks
    private HostEventService hostEventService;

    private User sampleHost(Long id) {
        return User.builder()
                .id(id)
                .fullName("Host One")
                .email("host" + id + "@peakpass.local")
                .role(UserRole.HOST)
                .active(true)
                .emailVerified(true)
                .build();
    }

    @Test
    void createEvent_savesDraftAndNeverPublishesAutomatically() {
        User host = sampleHost(20L);
        UpsertHostEventRequest req = new UpsertHostEventRequest(
                "Indie Rooftop Night",
                "Acoustic evening",
                "Antisocial Rooftop",
                "Mumbai",
                LocalDateTime.now().plusDays(15),
                null,
                "Music Concerts",
                null,
                false,
                List.of(new HostTicketTierInput(null, "General Admission", "Standing pass", new BigDecimal("599.00"), 50))
        );

        when(userRepository.findById(20L)).thenReturn(Optional.of(host));
        when(eventRepository.existsByNameIgnoreCaseAndVenueIgnoreCaseAndEventDate(any(), any(), any())).thenReturn(false);
        when(eventRepository.save(any(Event.class))).thenAnswer(inv -> {
            Event e = inv.getArgument(0);
            e.setId(300L);
            return e;
        });
        TicketType ga = TicketType.builder().id(1L).name("General Admission").active(true).build();
        when(ticketTypeRepository.findByNameIgnoreCase("General Admission")).thenReturn(Optional.of(ga));
        when(eventInventoryRepository.findByEventIdAndTicketTypeId(300L, 1L)).thenReturn(Optional.empty());
        when(eventInventoryRepository.save(any(EventInventory.class))).thenAnswer(inv -> inv.getArgument(0));
        when(eventInventoryRepository.findAllByEventIdWithDetails(300L)).thenReturn(List.of());

        HostEventSummaryResponse res = hostEventService.createEvent(20L, req);

        assertEquals(EventStatus.DRAFT, res.status());
        assertEquals(300L, res.id());
    }

    @Test
    void createEvent_rejectsSubmittingWithoutTicketTiers() {
        User host = sampleHost(20L);
        UpsertHostEventRequest req = new UpsertHostEventRequest(
                "No Tiers Yet",
                "Test",
                "Arena",
                "Delhi",
                LocalDateTime.now().plusDays(10),
                null,
                "Live Shows",
                null,
                true,
                List.of()
        );

        when(userRepository.findById(20L)).thenReturn(Optional.of(host));
        when(eventRepository.existsByNameIgnoreCaseAndVenueIgnoreCaseAndEventDate(any(), any(), any())).thenReturn(false);

        assertThrows(InvalidBookingRequestException.class, () -> hostEventService.createEvent(20L, req));
    }

    @Test
    void createEvent_rejectsHostWithUnverifiedEmail() {
        User unverifiedHost = User.builder()
                .id(21L)
                .fullName("Unverified Host")
                .email("unverified-host@peakpass.local")
                .role(UserRole.HOST)
                .active(true)
                .emailVerified(false)
                .build();
        UpsertHostEventRequest req = new UpsertHostEventRequest(
                "Blocked Event",
                "Desc",
                "Arena",
                "Mumbai",
                LocalDateTime.now().plusDays(12),
                null,
                "Music Concerts",
                null,
                false,
                List.of(new HostTicketTierInput(null, "GA", "Standing", new BigDecimal("499.00"), 20))
        );

        when(userRepository.findById(21L)).thenReturn(Optional.of(unverifiedHost));

        assertThrows(UnauthorizedReservationAccessException.class,
                () -> hostEventService.createEvent(21L, req));
    }

    @Test
    void getOwnedEvent_blocksOtherHostFromViewing() {
        User requester = sampleHost(20L);
        User otherHost = sampleHost(99L);
        Event otherEvent = TestDataFactory.sampleActiveEvent();
        otherEvent.setHost(otherHost);

        when(userRepository.findById(20L)).thenReturn(Optional.of(requester));
        when(eventRepository.findWithHostById(10L)).thenReturn(Optional.of(otherEvent));

        assertThrows(UnauthorizedReservationAccessException.class,
                () -> hostEventService.getOwnedEvent(20L, 10L));
    }

    @Test
    void getBookingsForHost_rejectsCrossHostEventFilter() {
        User requester = sampleHost(20L);
        User otherHost = sampleHost(99L);
        Event otherEvent = TestDataFactory.sampleActiveEvent();
        otherEvent.setHost(otherHost);

        when(userRepository.findById(20L)).thenReturn(Optional.of(requester));
        when(eventRepository.findWithHostById(10L)).thenReturn(Optional.of(otherEvent));

        assertThrows(UnauthorizedReservationAccessException.class,
                () -> hostEventService.getBookingsForHost(20L, 10L));
    }

    @Test
    void getDashboard_aggregatesHostOwnEventsAndRevenue() {
        User host = sampleHost(20L);
        Event event = TestDataFactory.sampleActiveEvent();
        event.setHost(host);
        User customer = TestDataFactory.sampleUser();
        EventInventory inv = TestDataFactory.sampleInventory(10, 8);
        inv.setEvent(event);
        Booking confirmed = TestDataFactory.sampleBooking(customer, inv, 2);

        when(userRepository.findById(20L)).thenReturn(Optional.of(host));
        when(eventRepository.findAllByHostIdWithHostOrderByCreatedAtDesc(20L)).thenReturn(List.of(event));
        when(bookingRepository.findHistoryByHostId(20L)).thenReturn(List.of(confirmed));
        when(eventInventoryRepository.findAllByEventIdWithDetails(10L)).thenReturn(List.of());

        HostDashboardResponse dashboard = hostEventService.getDashboard(20L);

        assertEquals(1L, dashboard.totalEvents());
        assertEquals(1L, dashboard.publishedEvents());
        assertEquals(2, dashboard.totalTicketsSold());
        assertEquals(1L, dashboard.totalConfirmedBookings());
        assertEquals(new BigDecimal("300.00"), dashboard.totalRevenue());
    }

    @Test
    void getDashboard_returnsFullEligibleRevenueAndExcludesRefundedBookings() {
        User host = sampleHost(20L);
        Event event = TestDataFactory.sampleActiveEvent();
        event.setHost(host);
        User customer = TestDataFactory.sampleUser();
        EventInventory inv = TestDataFactory.sampleInventory(50, 40);
        inv.setPrice(new BigDecimal("5000.00"));
        inv.setEvent(event);

        Booking eligible = TestDataFactory.sampleBooking(customer, inv, 10);
        eligible.setId(501L);
        eligible.setTotalAmount(new BigDecimal("50000.00"));
        Payment capturedPay = Payment.builder().id(801L).booking(eligible).status(PaymentStatus.CAPTURED).build();

        Booking refundedBooking = TestDataFactory.sampleBooking(customer, inv, 2);
        refundedBooking.setId(502L);
        refundedBooking.setStatus(BookingStatus.CANCELLED);
        refundedBooking.setTotalAmount(new BigDecimal("10000.00"));
        Payment refundedPay = Payment.builder().id(802L).booking(refundedBooking).status(PaymentStatus.REFUNDED).build();

        when(userRepository.findById(20L)).thenReturn(Optional.of(host));
        when(eventRepository.findAllByHostIdWithHostOrderByCreatedAtDesc(20L)).thenReturn(List.of(event));
        when(bookingRepository.findHistoryByHostId(20L)).thenReturn(List.of(eligible, refundedBooking));
        when(paymentRepository.findByBookingIdIn(List.of(501L, 502L))).thenReturn(List.of(capturedPay, refundedPay));
        when(eventInventoryRepository.findAllByEventIdWithDetails(10L)).thenReturn(List.of());

        HostDashboardResponse dashboard = hostEventService.getDashboard(20L);

        assertEquals(10, dashboard.totalTicketsSold());
        assertEquals(new BigDecimal("50000.00"), dashboard.totalRevenue());
    }

    @Test
    void updateEvent_allowsActiveEventEditAndBlocksCrossHostAndUndersizedCapacity() {
        User owner = sampleHost(20L);
        User attacker = sampleHost(99L);
        Event active = TestDataFactory.sampleActiveEvent();
        active.setHost(owner);
        TicketType ga = TicketType.builder().id(1L).name("General Admission").active(true).build();
        EventInventory inv = EventInventory.builder()
                .id(100L).event(active).ticketType(ga)
                .price(new BigDecimal("499.00")).totalQuantity(50).availableQuantity(45).build();

        UpsertHostEventRequest validUpdate = new UpsertHostEventRequest(
                "Updated Concert Title",
                "Updated desc",
                "New Arena",
                "Pune",
                LocalDateTime.now().plusDays(20),
                LocalDateTime.now().minusDays(1),
                "Music Concerts",
                "/images/events/peakpass-live.webp",
                true,
                List.of(new HostTicketTierInput(1L, "General Admission", null, new BigDecimal("799.00"), 60))
        );

        when(userRepository.findById(20L)).thenReturn(Optional.of(owner));
        when(userRepository.findById(99L)).thenReturn(Optional.of(attacker));
        when(eventRepository.findWithHostById(10L)).thenReturn(Optional.of(active));
        when(ticketTypeRepository.findById(1L)).thenReturn(Optional.of(ga));
        when(eventInventoryRepository.findByEventIdAndTicketTypeId(10L, 1L)).thenReturn(Optional.of(inv));
        when(bookingRepository.sumConfirmedQuantity(10L, 1L)).thenReturn(5L);
        when(ticketReservationRepository.sumActiveHeldQuantity(eq(10L), eq(1L), any())).thenReturn(2L);
        when(eventInventoryRepository.save(any(EventInventory.class))).thenAnswer(i -> i.getArgument(0));
        when(eventRepository.save(any(Event.class))).thenAnswer(i -> i.getArgument(0));
        when(eventInventoryRepository.findAllByEventIdWithDetails(10L)).thenReturn(List.of(inv));
        when(inventoryService.toAvailabilityResponse(inv)).thenAnswer(i -> {
            EventInventory saved = i.getArgument(0);
            int sold = saved.getTotalQuantity() - saved.getAvailableQuantity();
            return new InventoryAvailabilityResponse(
                    saved.getId(), 10L, active.getName(), 1L, "General Admission",
                    saved.getPrice(), saved.getTotalQuantity(), saved.getAvailableQuantity(),
                    sold, saved.getAvailableQuantity() > 0, 1L);
        });

        HostEventSummaryResponse updated = hostEventService.updateEvent(20L, 10L, validUpdate);

        assertEquals("Updated Concert Title", updated.name());
        assertEquals(EventStatus.ACTIVE, updated.status());
        assertEquals(new BigDecimal("799.00"), inv.getPrice());
        assertEquals(60, inv.getTotalQuantity());
        assertEquals(55, inv.getAvailableQuantity());

        assertThrows(UnauthorizedReservationAccessException.class,
                () -> hostEventService.updateEvent(99L, 10L, validUpdate));

        UpsertHostEventRequest underCap = new UpsertHostEventRequest(
                "Updated Concert Title", "Desc", "Arena", "Pune",
                LocalDateTime.now().plusDays(20), null, "Music Concerts", null, true,
                List.of(new HostTicketTierInput(1L, "General Admission", null, new BigDecimal("799.00"), 6))
        );
        assertThrows(InvalidBookingRequestException.class,
                () -> hostEventService.updateEvent(20L, 10L, underCap));
    }
}
