package com.peakpass.service;

import com.peakpass.config.RedisReservationProperties;
import com.peakpass.dto.BookingRequest;
import com.peakpass.dto.BookingResponse;
import com.peakpass.dto.ReservationResponse;
import com.peakpass.entity.Booking;
import com.peakpass.entity.EventInventory;
import com.peakpass.entity.TicketReservation;
import com.peakpass.entity.User;
import com.peakpass.enums.BookingStatus;
import com.peakpass.enums.ReservationStatus;
import com.peakpass.exception.InsufficientInventoryException;
import com.peakpass.exception.RedisUnavailableException;
import com.peakpass.exception.ReservationExpiredException;
import com.peakpass.exception.ReservationStateException;
import com.peakpass.exception.UnauthorizedReservationAccessException;
import com.peakpass.repository.BookingRepository;
import com.peakpass.repository.EventInventoryRepository;
import com.peakpass.repository.TicketReservationRepository;
import com.peakpass.repository.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataAccessResourceFailureException;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class RedisReservationServiceTest {

    @Mock
    private UserRepository userRepository;
    @Mock
    private EventInventoryRepository eventInventoryRepository;
    @Mock
    private TicketReservationRepository ticketReservationRepository;
    @Mock
    private BookingRepository bookingRepository;
    @Mock
    private RedisReservationGateway redisGateway;
    @Mock
    private RedisInventorySyncService inventorySyncService;
    @Mock
    private ReservationExpirationWorker expirationWorker;

    private RedisReservationService service;

    @BeforeEach
    void setUp() {
        RedisReservationProperties properties = new RedisReservationProperties();
        properties.setReservationTtlSeconds(300L);
        service = new RedisReservationService(
                userRepository,
                eventInventoryRepository,
                ticketReservationRepository,
                bookingRepository,
                redisGateway,
                inventorySyncService,
                expirationWorker,
                properties
        );
    }

    @Test
    void reserve_successfullyReservesInRedisAndPersistsInMysql() {
        User user = TestDataFactory.sampleUser();
        EventInventory inventory = TestDataFactory.sampleInventory(10, 5);
        BookingRequest request = new BookingRequest(1L, 10L, 20L, 1);

        when(userRepository.findById(1L)).thenReturn(Optional.of(user));
        when(eventInventoryRepository.findWithDetailsByEventIdAndTicketTypeId(10L, 20L))
                .thenReturn(Optional.of(inventory));
        when(redisGateway.reserveTickets(any(), eq(1L), eq(10L), eq(20L), eq(1),
                eq(new BigDecimal("150.00")), any(), any(), eq(null)))
                .thenReturn(new RedisReservationGateway.ReserveScriptResult(
                        RedisReservationGateway.ReserveOutcome.OK, "4"));
        when(ticketReservationRepository.save(any(TicketReservation.class)))
                .thenAnswer(inv -> inv.getArgument(0));

        ReservationResponse response = service.reserve(request, null);

        ArgumentCaptor<Instant> createdAtCaptor = ArgumentCaptor.forClass(Instant.class);
        ArgumentCaptor<Instant> expiresAtCaptor = ArgumentCaptor.forClass(Instant.class);
        verify(redisGateway).reserveTickets(any(), eq(1L), eq(10L), eq(20L), eq(1),
                eq(new BigDecimal("150.00")), createdAtCaptor.capture(), expiresAtCaptor.capture(), eq(null));

        assertEquals(ReservationStatus.HELD, response.status());
        assertEquals(new BigDecimal("150.00"), response.totalAmount());
        assertEquals(300L, java.time.Duration.between(createdAtCaptor.getValue(), expiresAtCaptor.getValue()).getSeconds());
        assertEquals(expiresAtCaptor.getValue(), response.expiresAt());
        assertNotNull(response.reservationId());
        verify(ticketReservationRepository).save(any(TicketReservation.class));
    }

    @Test
    void reserve_throwsInsufficientInventoryWhenRedisRejects() {
        User user = TestDataFactory.sampleUser();
        EventInventory inventory = TestDataFactory.sampleInventory(1, 1);
        BookingRequest request = new BookingRequest(1L, 10L, 20L, 1);

        when(userRepository.findById(1L)).thenReturn(Optional.of(user));
        when(eventInventoryRepository.findWithDetailsByEventIdAndTicketTypeId(10L, 20L))
                .thenReturn(Optional.of(inventory));
        when(redisGateway.reserveTickets(any(), eq(1L), eq(10L), eq(20L), eq(1),
                any(), any(), any(), eq(null)))
                .thenReturn(new RedisReservationGateway.ReserveScriptResult(
                        RedisReservationGateway.ReserveOutcome.INSUFFICIENT, "0"));

        assertThrows(InsufficientInventoryException.class, () -> service.reserve(request, null));
        verify(ticketReservationRepository, never()).save(any());
    }

    @Test
    void reserve_compensatesRedisWhenMysqlPersistFails() {
        User user = TestDataFactory.sampleUser();
        EventInventory inventory = TestDataFactory.sampleInventory(10, 5);
        BookingRequest request = new BookingRequest(1L, 10L, 20L, 2);

        when(userRepository.findById(1L)).thenReturn(Optional.of(user));
        when(eventInventoryRepository.findWithDetailsByEventIdAndTicketTypeId(10L, 20L))
                .thenReturn(Optional.of(inventory));
        when(redisGateway.reserveTickets(any(), eq(1L), eq(10L), eq(20L), eq(2),
                any(), any(), any(), eq(null)))
                .thenReturn(new RedisReservationGateway.ReserveScriptResult(
                        RedisReservationGateway.ReserveOutcome.OK, "3"));
        when(ticketReservationRepository.save(any(TicketReservation.class)))
                .thenThrow(new DataAccessResourceFailureException("MySQL connection lost"));

        assertThrows(DataAccessResourceFailureException.class, () -> service.reserve(request, null));
        verify(redisGateway).releaseTickets(any(), eq(10L), eq(20L), eq(2), eq(ReservationStatus.FAILED));
    }

    @Test
    void reserve_returnsExistingReservationOnIdempotencyKeyHit() {
        User user = TestDataFactory.sampleUser();
        EventInventory inventory = TestDataFactory.sampleInventory(10, 5);
        TicketReservation existing = TestDataFactory.sampleHeldReservation(user, inventory, 1);
        BookingRequest request = new BookingRequest(1L, 10L, 20L, 1);

        when(ticketReservationRepository.findWithDetailsByUserIdAndIdempotencyKey(1L, "idem-1"))
                .thenReturn(Optional.of(existing));

        ReservationResponse response = service.reserve(request, "idem-1");

        assertEquals(existing.getReservationId(), response.reservationId());
        verifyNoInteractions(redisGateway);
    }

    @Test
    void confirmReservation_createsBookingAndHandlesRedisSyncFailureGracefully() {
        User user = TestDataFactory.sampleUser();
        EventInventory inventory = TestDataFactory.sampleInventory(10, 5);
        TicketReservation reservation = TestDataFactory.sampleHeldReservation(user, inventory, 2);

        when(ticketReservationRepository.findByReservationIdForUpdate(reservation.getReservationId()))
                .thenReturn(Optional.of(reservation));
        when(eventInventoryRepository.decrementAvailableQuantityAtomically(100L, 2)).thenReturn(1);
        when(bookingRepository.save(any(Booking.class))).thenAnswer(inv -> {
            Booking b = inv.getArgument(0);
            b.setId(901L);
            return b;
        });
        when(ticketReservationRepository.save(reservation)).thenReturn(reservation);
        when(redisGateway.confirmReservation(eq(reservation.getReservationId()), any()))
                .thenThrow(new RedisUnavailableException("Redis down"));

        BookingResponse response = service.confirmReservation(reservation.getReservationId(), 1L);

        assertEquals(901L, response.id());
        assertEquals(BookingStatus.CONFIRMED, response.status());
        assertEquals(ReservationStatus.CONFIRMED, reservation.getStatus());
    }

    @Test
    void confirmReservation_isIdempotentWhenAlreadyConfirmed() {
        User user = TestDataFactory.sampleUser();
        EventInventory inventory = TestDataFactory.sampleInventory(10, 5);
        TicketReservation reservation = TestDataFactory.sampleHeldReservation(user, inventory, 1);
        Booking existingBooking = TestDataFactory.sampleBooking(user, inventory, 1);
        reservation.setStatus(ReservationStatus.CONFIRMED);
        reservation.setBooking(existingBooking);

        when(ticketReservationRepository.findByReservationIdForUpdate(reservation.getReservationId()))
                .thenReturn(Optional.of(reservation));

        BookingResponse response = service.confirmReservation(reservation.getReservationId(), 1L);

        assertEquals(existingBooking.getBookingReference(), response.bookingReference());
        verifyNoInteractions(bookingRepository, redisGateway);
        verify(eventInventoryRepository, never()).decrementAvailableQuantityAtomically(any(), anyInt());
    }

    @Test
    void confirmReservation_rejectsExpiredReservationAndTriggersExpiration() {
        User user = TestDataFactory.sampleUser();
        EventInventory inventory = TestDataFactory.sampleInventory(10, 5);
        TicketReservation reservation = TestDataFactory.sampleHeldReservation(user, inventory, 1);
        reservation.setExpiresAt(Instant.now().minusSeconds(5));

        when(ticketReservationRepository.findByReservationIdForUpdate(reservation.getReservationId()))
                .thenReturn(Optional.of(reservation));

        assertThrows(ReservationExpiredException.class,
                () -> service.confirmReservation(reservation.getReservationId(), 1L));
        verify(expirationWorker).expireHeldReservationInCurrentTransaction(reservation);
        verifyNoInteractions(bookingRepository);
    }

    @Test
    void confirmReservation_rejectsUnauthorizedUser() {
        User user = TestDataFactory.sampleUser();
        EventInventory inventory = TestDataFactory.sampleInventory(10, 5);
        TicketReservation reservation = TestDataFactory.sampleHeldReservation(user, inventory, 1);

        when(ticketReservationRepository.findByReservationIdForUpdate(reservation.getReservationId()))
                .thenReturn(Optional.of(reservation));

        assertThrows(UnauthorizedReservationAccessException.class,
                () -> service.confirmReservation(reservation.getReservationId(), 999L));
        verifyNoInteractions(bookingRepository, redisGateway);
    }

    @Test
    void cancelReservation_releasesRedisOnceAndIsIdempotentOnRepeat() {
        User user = TestDataFactory.sampleUser();
        EventInventory inventory = TestDataFactory.sampleInventory(10, 5);
        TicketReservation reservation = TestDataFactory.sampleHeldReservation(user, inventory, 2);

        when(ticketReservationRepository.findByReservationIdForUpdate(reservation.getReservationId()))
                .thenReturn(Optional.of(reservation));
        when(redisGateway.releaseTickets(
                reservation.getReservationId(), 10L, 20L, 2, ReservationStatus.CANCELLED))
                .thenReturn("RELEASED");
        when(ticketReservationRepository.save(reservation)).thenReturn(reservation);

        ReservationResponse first = service.cancelReservation(reservation.getReservationId(), 1L);
        assertEquals(ReservationStatus.CANCELLED, first.status());

        ReservationResponse second = service.cancelReservation(reservation.getReservationId(), 1L);
        assertEquals(ReservationStatus.CANCELLED, second.status());

        verify(redisGateway).releaseTickets(
                reservation.getReservationId(), 10L, 20L, 2, ReservationStatus.CANCELLED);
    }

    @Test
    void cancelReservation_rejectsConfirmedReservation() {
        User user = TestDataFactory.sampleUser();
        EventInventory inventory = TestDataFactory.sampleInventory(10, 5);
        TicketReservation reservation = TestDataFactory.sampleHeldReservation(user, inventory, 1);
        reservation.setStatus(ReservationStatus.CONFIRMED);

        when(ticketReservationRepository.findByReservationIdForUpdate(reservation.getReservationId()))
                .thenReturn(Optional.of(reservation));

        assertThrows(ReservationStateException.class,
                () -> service.cancelReservation(reservation.getReservationId(), 1L));
        verifyNoInteractions(redisGateway);
    }

    @Test
    void reserve_rejectsEventMoreThan30DaysAwayBeforeOpeningDate() {
        User user = TestDataFactory.sampleUser();
        EventInventory comingSoonInv = TestDataFactory.sampleInventory(50, 50);
        comingSoonInv.setEvent(TestDataFactory.sampleComingSoonEvent());

        when(userRepository.findById(1L)).thenReturn(Optional.of(user));
        when(eventInventoryRepository.findWithDetailsByEventIdAndTicketTypeId(11L, 20L))
                .thenReturn(Optional.of(comingSoonInv));

        BookingRequest request = new BookingRequest(1L, 11L, 20L, 1);
        assertThrows(com.peakpass.exception.InvalidBookingRequestException.class,
                () -> service.reserve(request, null));
        verifyNoInteractions(redisGateway);
    }

    @Test
    void reserve_rejectsPastEvent() {
        User user = TestDataFactory.sampleUser();
        EventInventory pastInv = TestDataFactory.sampleInventory(50, 10);
        pastInv.setEvent(TestDataFactory.samplePastEvent());

        when(userRepository.findById(1L)).thenReturn(Optional.of(user));
        when(eventInventoryRepository.findWithDetailsByEventIdAndTicketTypeId(12L, 20L))
                .thenReturn(Optional.of(pastInv));

        BookingRequest request = new BookingRequest(1L, 12L, 20L, 1);
        assertThrows(com.peakpass.exception.InvalidBookingRequestException.class,
                () -> service.reserve(request, null));
        verifyNoInteractions(redisGateway);
    }

    @Test
    void reserve_throwsConflictWhenIdempotencyKeyReusedWithDifferentPayloadInMysql() {
        User user = TestDataFactory.sampleUser();
        EventInventory inventory = TestDataFactory.sampleInventory(10, 5);
        TicketReservation existing = TestDataFactory.sampleHeldReservation(user, inventory, 2);
        BookingRequest differentQuantity = new BookingRequest(1L, 10L, 20L, 1);

        when(ticketReservationRepository.findWithDetailsByUserIdAndIdempotencyKey(1L, "idem-mismatch"))
                .thenReturn(Optional.of(existing));

        assertThrows(ReservationStateException.class,
                () -> service.reserve(differentQuantity, "idem-mismatch"));
        verifyNoInteractions(redisGateway);
    }

    @Test
    void reserve_throwsConflictWhenRedisReportsIdempotencyPayloadConflict() {
        User user = TestDataFactory.sampleUser();
        EventInventory inventory = TestDataFactory.sampleInventory(10, 5);
        BookingRequest request = new BookingRequest(1L, 10L, 20L, 3);

        when(userRepository.findById(1L)).thenReturn(Optional.of(user));
        when(eventInventoryRepository.findWithDetailsByEventIdAndTicketTypeId(10L, 20L))
                .thenReturn(Optional.of(inventory));
        when(redisGateway.reserveTickets(any(), eq(1L), eq(10L), eq(20L), eq(3),
                any(), any(), any(), eq("idem-redis-conflict")))
                .thenReturn(new RedisReservationGateway.ReserveScriptResult(
                        RedisReservationGateway.ReserveOutcome.IDEMPOTENCY_CONFLICT, "RES-OLD"));

        assertThrows(ReservationStateException.class,
                () -> service.reserve(request, "idem-redis-conflict"));
        verify(ticketReservationRepository, never()).save(any());
    }

    @Test
    void reserve_clearsRedisIdempotencyKeyWhenMysqlPersistFails() {
        User user = TestDataFactory.sampleUser();
        EventInventory inventory = TestDataFactory.sampleInventory(10, 5);
        BookingRequest request = new BookingRequest(1L, 10L, 20L, 2);

        when(userRepository.findById(1L)).thenReturn(Optional.of(user));
        when(eventInventoryRepository.findWithDetailsByEventIdAndTicketTypeId(10L, 20L))
                .thenReturn(Optional.of(inventory));
        when(redisGateway.reserveTickets(any(), eq(1L), eq(10L), eq(20L), eq(2),
                any(), any(), any(), eq("idem-fail-1")))
                .thenReturn(new RedisReservationGateway.ReserveScriptResult(
                        RedisReservationGateway.ReserveOutcome.OK, "3"));
        when(ticketReservationRepository.save(any(TicketReservation.class)))
                .thenThrow(new DataAccessResourceFailureException("MySQL connection lost"));

        assertThrows(DataAccessResourceFailureException.class,
                () -> service.reserve(request, "idem-fail-1"));
        verify(redisGateway).releaseTickets(any(), eq(10L), eq(20L), eq(2), eq(ReservationStatus.FAILED));
        verify(redisGateway).clearIdempotencyKeyIfMatches(eq(1L), eq("idem-fail-1"), any());
    }
}
