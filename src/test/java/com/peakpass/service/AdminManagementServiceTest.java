package com.peakpass.service;

import com.peakpass.config.JwtProperties;
import com.peakpass.dto.AdminBookingDetailResponse;
import com.peakpass.dto.AdminEventResponse;
import com.peakpass.dto.AdminOverviewResponse;
import com.peakpass.dto.HostApplicationResponse;
import com.peakpass.dto.InventoryAvailabilityResponse;
import com.peakpass.dto.UpsertAdminEventRequest;
import com.peakpass.dto.UserResponse;
import com.peakpass.entity.Booking;
import com.peakpass.entity.Event;
import com.peakpass.entity.EventInventory;
import com.peakpass.entity.HostApplication;
import com.peakpass.entity.Payment;
import com.peakpass.entity.User;
import com.peakpass.enums.BookingStatus;
import com.peakpass.enums.EventStatus;
import com.peakpass.enums.HostApplicationStatus;
import com.peakpass.enums.PaymentStatus;
import com.peakpass.enums.UserRole;
import com.peakpass.exception.InvalidBookingRequestException;
import com.peakpass.repository.BookingRepository;
import com.peakpass.repository.EventInventoryRepository;
import com.peakpass.repository.EventRepository;
import com.peakpass.repository.HostApplicationRepository;
import com.peakpass.repository.PaymentRepository;
import com.peakpass.repository.TicketReservationRepository;
import com.peakpass.repository.TicketTypeRepository;
import com.peakpass.repository.UserRepository;
import com.peakpass.security.JwtService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AdminManagementServiceTest {

    @Mock
    private UserRepository userRepository;
    @Mock
    private HostApplicationRepository hostApplicationRepository;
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
    private InventoryService inventoryService;

    private AdminManagementService adminService;

    @BeforeEach
    void setUp() {
        UserService userService = new UserService(userRepository);
        TicketTypeService ticketTypeService = new TicketTypeService(ticketTypeRepository);
        JwtProperties jwtProperties = new JwtProperties();
        jwtProperties.setSecret("peakpass-test-jwt-secret-key-at-least-32-bytes");
        JwtService jwtService = new JwtService(jwtProperties);
        HostApplicationService hostApplicationService = new HostApplicationService(
                hostApplicationRepository, userRepository, jwtService, userService);
        adminService = new AdminManagementService(
                userRepository,
                hostApplicationRepository,
                eventRepository,
                eventInventoryRepository,
                ticketTypeRepository,
                bookingRepository,
                paymentRepository,
                ticketReservationRepository,
                userService,
                ticketTypeService,
                hostApplicationService,
                inventoryService
        );
    }

    @Test
    void approveAndPublishEvent_publishesPendingEventAndSyncsRedis() {
        Event pending = TestDataFactory.sampleActiveEvent();
        pending.setStatus(EventStatus.PENDING_APPROVAL);
        EventInventory inv = TestDataFactory.sampleInventory(20, 20);
        inv.setEvent(pending);

        when(eventRepository.findWithHostById(10L)).thenReturn(Optional.of(pending));
        when(eventInventoryRepository.findAllByEventIdWithDetails(10L)).thenReturn(List.of(inv));
        when(eventRepository.save(any(Event.class))).thenAnswer(i -> i.getArgument(0));
        when(inventoryService.toAvailabilityResponse(inv)).thenReturn(new InventoryAvailabilityResponse(
                100L, 10L, pending.getName(), 20L, "VIP", new BigDecimal("499.00"), 20, 20, 0, true, 0L));

        AdminEventResponse res = adminService.approveAndPublishEvent(1L, 10L);

        assertEquals(EventStatus.ACTIVE, res.status());
        verify(inventoryService).syncRedisSafely(10L, 20L);
    }

    @Test
    void approveAndPublishEvent_rejectsEventWithoutInventory() {
        Event pending = TestDataFactory.sampleActiveEvent();
        pending.setStatus(EventStatus.PENDING_APPROVAL);

        when(eventRepository.findWithHostById(10L)).thenReturn(Optional.of(pending));
        when(eventInventoryRepository.findAllByEventIdWithDetails(10L)).thenReturn(List.of());

        assertThrows(InvalidBookingRequestException.class, () -> adminService.approveAndPublishEvent(1L, 10L));
    }

    @Test
    void editEvent_updatesEventMetadata() {
        Event existing = TestDataFactory.sampleActiveEvent();
        when(eventRepository.findWithHostById(10L)).thenReturn(Optional.of(existing));
        when(eventRepository.save(any(Event.class))).thenAnswer(i -> i.getArgument(0));
        when(eventInventoryRepository.findAllByEventIdWithDetails(10L)).thenReturn(List.of());

        UpsertAdminEventRequest req = new UpsertAdminEventRequest(
                "Updated Event Name",
                "Updated description",
                "Updated Venue",
                "Mumbai",
                LocalDateTime.now().plusDays(20),
                LocalDateTime.now().minusDays(1),
                "Music Concerts",
                "/images/events/peakpass-live.webp",
                true
        );

        AdminEventResponse updated = adminService.editEvent(10L, req);

        assertEquals("Updated Event Name", updated.name());
        assertEquals("Mumbai", updated.city());
    }

    @Test
    void removeEvent_blocksDeleteWhenBookingsExistAndDeletesUnused() {
        Event ev = TestDataFactory.sampleActiveEvent();
        when(eventRepository.findById(10L)).thenReturn(Optional.of(ev));
        when(bookingRepository.existsByEventId(10L)).thenReturn(true);

        assertThrows(InvalidBookingRequestException.class, () -> adminService.removeEvent(10L));

        when(bookingRepository.existsByEventId(10L)).thenReturn(false);
        when(ticketReservationRepository.existsByEventId(10L)).thenReturn(false);
        when(eventInventoryRepository.findAllByEventIdWithDetails(10L)).thenReturn(List.of());

        adminService.removeEvent(10L);
        verify(eventRepository).delete(ev);
    }

    @Test
    void unpublishEvent_movesActiveToUnpublished() {
        Event active = TestDataFactory.sampleActiveEvent();
        when(eventRepository.findWithHostById(10L)).thenReturn(Optional.of(active));
        when(eventRepository.save(any(Event.class))).thenAnswer(i -> i.getArgument(0));
        when(eventInventoryRepository.findAllByEventIdWithDetails(10L)).thenReturn(List.of());

        AdminEventResponse res = adminService.unpublishEvent(1L, 10L);

        assertEquals(EventStatus.UNPUBLISHED, res.status());
    }

    @Test
    void updateUserActive_preventsAdminSelfSuspensionAndSuspendsHost() {
        assertThrows(InvalidBookingRequestException.class, () -> adminService.updateUserActive(1L, 1L, false));

        User host = User.builder().id(8L).fullName("Host").email("h@x.com").role(UserRole.HOST).active(true).build();
        when(userRepository.findById(8L)).thenReturn(Optional.of(host));
        when(userRepository.save(any(User.class))).thenAnswer(i -> i.getArgument(0));

        UserResponse updated = adminService.updateUserActive(1L, 8L, false);
        assertFalse(updated.active());
    }

    @Test
    void getOverview_returnsAggregatedPlatformMetricsAndTicketStats() {
        Payment p1 = Payment.builder().amount(new BigDecimal("499.00")).status(PaymentStatus.CAPTURED).build();
        Payment p2 = Payment.builder().amount(new BigDecimal("1000.00")).status(PaymentStatus.CAPTURED).build();
        EventInventory inv = TestDataFactory.sampleInventory(20, 14);

        when(paymentRepository.findByStatusWithDetailsOrderByCreatedAtDesc(PaymentStatus.CAPTURED))
                .thenReturn(List.of(p1, p2));
        when(eventInventoryRepository.findAllWithDetails()).thenReturn(List.of(inv));
        when(userRepository.count()).thenReturn(10L);
        when(userRepository.countByRole(UserRole.USER)).thenReturn(7L);
        when(userRepository.countByRole(UserRole.HOST)).thenReturn(2L);
        when(hostApplicationRepository.countByStatus(HostApplicationStatus.PENDING)).thenReturn(3L);
        when(eventRepository.count()).thenReturn(4L);
        when(eventRepository.countByStatus(EventStatus.ACTIVE)).thenReturn(2L);
        when(eventRepository.countByStatus(EventStatus.PENDING_APPROVAL)).thenReturn(1L);
        when(bookingRepository.count()).thenReturn(5L);
        when(bookingRepository.countByStatus(BookingStatus.CONFIRMED)).thenReturn(3L);

        AdminOverviewResponse overview = adminService.getOverview();

        assertEquals(10L, overview.totalUsers());
        assertEquals(7L, overview.totalStandardUsers());
        assertEquals(2L, overview.totalHosts());
        assertEquals(3L, overview.pendingHostApplications());
        assertEquals(6L, overview.totalTicketsSold());
        assertEquals(14L, overview.totalTicketsAvailable());
        assertEquals(2L, overview.successfulPayments());
        assertEquals(new BigDecimal("1499.00"), overview.grossTicketSales());
        assertEquals(new BigDecimal("299.80"), overview.totalRevenue());
    }

    @Test
    void getOverview_calculatesTwentyPercentOfFiftyThousandAndExcludesCancelledBookings() {
        Booking confirmed = Booking.builder().id(1L).status(BookingStatus.CONFIRMED).build();
        Booking cancelled = Booking.builder().id(2L).status(BookingStatus.CANCELLED).build();
        Payment eligible = Payment.builder().amount(new BigDecimal("50000.00")).status(PaymentStatus.CAPTURED).booking(confirmed).build();
        Payment cancelledPay = Payment.builder().amount(new BigDecimal("25000.00")).status(PaymentStatus.CAPTURED).booking(cancelled).build();

        when(paymentRepository.findByStatusWithDetailsOrderByCreatedAtDesc(PaymentStatus.CAPTURED))
                .thenReturn(List.of(eligible, cancelledPay));
        when(eventInventoryRepository.findAllWithDetails()).thenReturn(List.of());

        AdminOverviewResponse overview = adminService.getOverview();

        assertEquals(1L, overview.successfulPayments());
        assertEquals(new BigDecimal("50000.00"), overview.grossTicketSales());
        assertEquals(new BigDecimal("10000.00"), overview.totalRevenue());
    }

    @Test
    void approveHostApplication_promotesUserToHostAndMarksApproved() {
        User admin = User.builder().id(1L).email("admin@peakpass.in").role(UserRole.ADMIN).build();
        User applicant = User.builder().id(5L).fullName("Riya").email("riya@peakpass.in").role(UserRole.USER).active(true).build();
        HostApplication pendingApp = HostApplication.builder()
                .id(20L)
                .user(applicant)
                .organizerName("Riya")
                .organizationName("Riya Live")
                .contactEmail("riya@peakpass.in")
                .contactPhone("9876543210")
                .status(HostApplicationStatus.PENDING)
                .build();

        when(hostApplicationRepository.findWithDetailsById(20L)).thenReturn(Optional.of(pendingApp));
        when(userRepository.findById(1L)).thenReturn(Optional.of(admin));
        when(userRepository.save(any(User.class))).thenAnswer(i -> i.getArgument(0));
        when(hostApplicationRepository.save(any(HostApplication.class))).thenAnswer(i -> i.getArgument(0));

        HostApplicationResponse res = adminService.approveHostApplication(1L, 20L);

        assertEquals(HostApplicationStatus.APPROVED, res.status());
        assertEquals(UserRole.HOST, applicant.getRole());
        verify(userRepository).save(applicant);
    }

    @Test
    void rejectHostApplication_marksRejectedAndPreservesUserRole() {
        User admin = User.builder().id(1L).email("admin@peakpass.in").role(UserRole.ADMIN).build();
        User applicant = User.builder().id(5L).fullName("Riya").email("riya@peakpass.in").role(UserRole.USER).active(true).build();
        HostApplication pendingApp = HostApplication.builder()
                .id(21L)
                .user(applicant)
                .organizerName("Riya")
                .organizationName("Riya Live")
                .contactEmail("riya@peakpass.in")
                .contactPhone("9876543210")
                .status(HostApplicationStatus.PENDING)
                .build();

        when(hostApplicationRepository.findWithDetailsById(21L)).thenReturn(Optional.of(pendingApp));
        when(userRepository.findById(1L)).thenReturn(Optional.of(admin));
        when(hostApplicationRepository.save(any(HostApplication.class))).thenAnswer(i -> i.getArgument(0));

        HostApplicationResponse res = adminService.rejectHostApplication(1L, 21L, "Incomplete organizer details");

        assertEquals(HostApplicationStatus.REJECTED, res.status());
        assertEquals("Incomplete organizer details", res.rejectionReason());
        assertEquals(UserRole.USER, applicant.getRole());
    }

    @Test
    void getPendingHostApplicationCount_returnsDatabasePendingCount() {
        when(hostApplicationRepository.countByStatus(HostApplicationStatus.PENDING)).thenReturn(4L);
        assertEquals(4L, adminService.getPendingHostApplicationCount());
    }
}
