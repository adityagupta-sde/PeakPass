package com.peakpass.service;

import com.peakpass.dto.BookingResponse;
import com.peakpass.dto.TicketVerificationResponse;
import com.peakpass.entity.Booking;
import com.peakpass.entity.Event;
import com.peakpass.entity.EventInventory;
import com.peakpass.entity.Payment;
import com.peakpass.entity.User;
import com.peakpass.enums.BookingStatus;
import com.peakpass.enums.PaymentStatus;
import com.peakpass.enums.RefundStatus;
import com.peakpass.enums.UserRole;
import com.peakpass.exception.ReservationStateException;
import com.peakpass.exception.ResourceNotFoundException;
import com.peakpass.exception.UnauthorizedReservationAccessException;
import com.peakpass.repository.BookingRepository;
import com.peakpass.repository.EventInventoryRepository;
import com.peakpass.repository.EventRepository;
import com.peakpass.repository.PaymentRepository;
import com.peakpass.repository.UserRepository;
import com.peakpass.security.PeakPassUserPrincipal;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class BookingQueryServiceTest {

    @Mock
    private BookingRepository bookingRepository;

    @Mock
    private UserRepository userRepository;

    @Mock
    private EventRepository eventRepository;

    @Mock
    private EventInventoryRepository eventInventoryRepository;

    @Mock
    private PaymentRepository paymentRepository;

    @Mock
    private PaymentService paymentService;

    @InjectMocks
    private BookingQueryService bookingQueryService;

    @Test
    void getBookingById_returnsBookingDetails() {
        User user = TestDataFactory.sampleUser();
        EventInventory inventory = TestDataFactory.sampleInventory(10, 8);
        Booking booking = TestDataFactory.sampleBooking(user, inventory, 2);

        when(bookingRepository.findDetailedById(500L)).thenReturn(Optional.of(booking));

        BookingResponse response = bookingQueryService.getBookingById(500L);

        assertEquals(500L, response.id());
        assertEquals("PP-TEST12345678", response.bookingReference());
        assertEquals("Alice Johnson", response.userFullName());
        assertEquals(BookingStatus.CONFIRMED, response.status());
        assertEquals("/images/events/peakpass-live.webp", response.eventBannerUrl());
        assertNotNull(response.ticketVerificationToken());
        assertFalse(response.entryUsed());
    }

    @Test
    void getBookingById_throwsWhenMissing() {
        when(bookingRepository.findDetailedById(999L)).thenReturn(Optional.empty());

        assertThrows(ResourceNotFoundException.class, () -> bookingQueryService.getBookingById(999L));
    }

    @Test
    void getBookingHistory_filtersByUserId() {
        User user = TestDataFactory.sampleUser();
        EventInventory inventory = TestDataFactory.sampleInventory(10, 8);
        Booking booking = TestDataFactory.sampleBooking(user, inventory, 2);

        when(userRepository.existsById(1L)).thenReturn(true);
        when(bookingRepository.findHistoryByUserId(1L)).thenReturn(List.of(booking));

        List<BookingResponse> history = bookingQueryService.getBookingHistory(1L, null);

        assertEquals(1, history.size());
        verify(bookingRepository).findHistoryByUserId(1L);
    }

    @Test
    void getBookingHistory_throwsWhenFilteredUserMissing() {
        when(userRepository.existsById(88L)).thenReturn(false);

        assertThrows(ResourceNotFoundException.class, () -> bookingQueryService.getBookingHistory(88L, null));
        verifyNoInteractions(bookingRepository);
    }

    @Test
    void getBookingHistory_returnsAllWhenNoFilters() {
        User user = TestDataFactory.sampleUser();
        EventInventory inventory = TestDataFactory.sampleInventory(10, 8);
        Booking booking = TestDataFactory.sampleBooking(user, inventory, 1);

        when(bookingRepository.findAllHistory()).thenReturn(List.of(booking));

        List<BookingResponse> history = bookingQueryService.getBookingHistory(null, null);

        assertEquals(1, history.size());
        verify(bookingRepository).findAllHistory();
    }

    @Test
    void getBookingHistoryForPrincipal_blocksCustomerFromReadingOtherUsersOrEvents() {
        PeakPassUserPrincipal customer = new PeakPassUserPrincipal(1L, "c@x.com", "Cust", UserRole.USER);

        assertThrows(UnauthorizedReservationAccessException.class,
                () -> bookingQueryService.getBookingHistoryForPrincipal(2L, null, customer));
        assertThrows(UnauthorizedReservationAccessException.class,
                () -> bookingQueryService.getBookingHistoryForPrincipal(null, 10L, customer));
    }

    @Test
    void getBookingByIdForPrincipal_allowsHostOfEventAndBlocksOtherCustomer() {
        User customer = TestDataFactory.sampleUser();
        User host = User.builder().id(50L).fullName("Host").email("h@x.com").role(UserRole.HOST).build();
        EventInventory inv = TestDataFactory.sampleInventory(10, 8);
        Event ev = inv.getEvent();
        ev.setHost(host);
        Booking booking = TestDataFactory.sampleBooking(customer, inv, 1);

        when(bookingRepository.findDetailedById(500L)).thenReturn(Optional.of(booking));

        PeakPassUserPrincipal hostPrincipal = new PeakPassUserPrincipal(50L, "h@x.com", "Host", UserRole.HOST);
        PeakPassUserPrincipal otherCustomer = new PeakPassUserPrincipal(77L, "other@x.com", "Other", UserRole.USER);

        BookingResponse hostView = bookingQueryService.getBookingByIdForPrincipal(500L, hostPrincipal);
        assertEquals(500L, hostView.id());
        assertThrows(UnauthorizedReservationAccessException.class,
                () -> bookingQueryService.getBookingByIdForPrincipal(500L, otherCustomer));
    }

    @Test
    void buildConfirmedBooking_generatesUnguessableUniqueVerificationTokens() {
        User user = TestDataFactory.sampleUser();
        EventInventory inv = TestDataFactory.sampleInventory(10, 8);

        Booking first = BookingSupport.buildConfirmedBooking(user, inv, 1);
        Booking second = BookingSupport.buildConfirmedBooking(user, inv, 1);

        assertNotNull(first.getTicketVerificationToken());
        assertTrue(first.getTicketVerificationToken().startsWith("PKT."));
        assertTrue(first.getTicketVerificationToken().length() >= 45);
        assertNotEquals(first.getTicketVerificationToken(), second.getTicketVerificationToken());
        assertNotNull(first.getEntryCode());
        assertEquals(8, first.getEntryCode().length());
        assertNotEquals(first.getEntryCode(), second.getEntryCode());
        assertFalse(first.isEntryUsed());
    }

    @Test
    void verifyAndCheckInTicket_acceptsManualEntryCodeRegardlessOfHyphenOrCase() {
        User customer = TestDataFactory.sampleUser();
        EventInventory inv = TestDataFactory.sampleInventory(50, 48);
        Booking booking = TestDataFactory.sampleBooking(customer, inv, 2);
        PeakPassUserPrincipal adminPrincipal = new PeakPassUserPrincipal(1L, "admin@peakpass.in", "Admin", UserRole.ADMIN);

        when(bookingRepository.findDetailedByTicketVerificationToken("8k7m-2p9q")).thenReturn(Optional.empty());
        when(bookingRepository.findDetailedByEntryCode("8K7M2P9Q")).thenReturn(Optional.of(booking));
        when(bookingRepository.markEntryUsedAtomically(eq(500L), any(), eq(1L))).thenReturn(1);

        TicketVerificationResponse res = bookingQueryService.verifyAndCheckInTicket(" 8k7m-2p9q ", adminPrincipal);

        assertTrue(res.valid());
        assertEquals("8K7M2P9Q", res.entryCode());
        assertEquals("VALID_ENTRY", res.verificationStatus());
    }

    @Test
    void cancelConfirmedBooking_cancelsRestoresInventoryInitiatesRefundAndInvalidatesQr() {
        User user = TestDataFactory.sampleUser();
        EventInventory inv = TestDataFactory.sampleInventory(50, 48);
        Booking booking = TestDataFactory.sampleBooking(user, inv, 2);
        Payment refunded = Payment.builder()
                .id(800L)
                .status(PaymentStatus.REFUNDED)
                .refundStatus(RefundStatus.PROCESSED)
                .razorpayRefundId("rfnd_TEST123")
                .build();

        when(bookingRepository.findDetailedById(500L)).thenReturn(Optional.of(booking));
        when(bookingRepository.save(booking)).thenReturn(booking);
        when(paymentService.initiateRefundForCancelledBooking(eq(booking), any())).thenReturn(refunded);

        BookingResponse cancelled = bookingQueryService.cancelConfirmedBooking(500L, 1L, false);

        assertEquals(BookingStatus.CANCELLED, cancelled.status());
        assertEquals("Alice Johnson", cancelled.userFullName());
        assertEquals(RefundStatus.PROCESSED, cancelled.refundStatus());
        assertEquals("rfnd_TEST123", cancelled.razorpayRefundId());
        assertEquals(null, cancelled.ticketVerificationToken());
        assertEquals(null, cancelled.entryCode());
        verify(eventInventoryRepository).incrementAvailableQuantityAtomically(100L, 2);
        verify(paymentService).initiateRefundForCancelledBooking(eq(booking), any());
    }

    @Test
    void verifyAndCheckInTicket_acceptsConfirmedUnusedTicketAndRejectsSecondUseAndTamperedTokens() {
        User customer = TestDataFactory.sampleUser();
        User host = User.builder().id(50L).fullName("Host").email("h@x.com").role(UserRole.HOST).build();
        EventInventory inv = TestDataFactory.sampleInventory(10, 8);
        inv.getEvent().setHost(host);
        Booking booking = TestDataFactory.sampleBooking(customer, inv, 2);

        PeakPassUserPrincipal adminPrincipal = new PeakPassUserPrincipal(1L, "admin@peakpass.in", "Admin", UserRole.ADMIN);
        PeakPassUserPrincipal hostPrincipal = new PeakPassUserPrincipal(50L, "h@x.com", "Host", UserRole.HOST);
        PeakPassUserPrincipal otherHostPrincipal = new PeakPassUserPrincipal(51L, "other@x.com", "OtherHost", UserRole.HOST);
        PeakPassUserPrincipal userPrincipal = new PeakPassUserPrincipal(1L, "alice@peakpass.local", "Alice", UserRole.USER);

        when(bookingRepository.findDetailedByTicketVerificationToken(booking.getTicketVerificationToken()))
                .thenReturn(Optional.of(booking));
        when(bookingRepository.markEntryUsedAtomically(eq(500L), any(), eq(50L))).thenReturn(1);

        TicketVerificationResponse verified = bookingQueryService.verifyAndCheckInTicket(
                booking.getTicketVerificationToken(), hostPrincipal);
        assertTrue(verified.valid());
        assertEquals("VALID_ENTRY", verified.verificationStatus());
        assertTrue(verified.entryUsed());

        assertThrows(UnauthorizedReservationAccessException.class,
                () -> bookingQueryService.verifyAndCheckInTicket(booking.getTicketVerificationToken(), userPrincipal));
        assertThrows(UnauthorizedReservationAccessException.class,
                () -> bookingQueryService.verifyAndCheckInTicket(booking.getTicketVerificationToken(), otherHostPrincipal));

        when(bookingRepository.findDetailedByTicketVerificationToken("PKT.TAMPERED_FAKE")).thenReturn(Optional.empty());
        assertThrows(ResourceNotFoundException.class,
                () -> bookingQueryService.verifyAndCheckInTicket("PKT.TAMPERED_FAKE", adminPrincipal));

        booking.setEntryUsed(true);
        assertThrows(ReservationStateException.class,
                () -> bookingQueryService.verifyAndCheckInTicket(booking.getTicketVerificationToken(), adminPrincipal));

        booking.setEntryUsed(false);
        booking.setStatus(BookingStatus.CANCELLED);
        assertThrows(ReservationStateException.class,
                () -> bookingQueryService.verifyAndCheckInTicket(booking.getTicketVerificationToken(), adminPrincipal));
    }
}
