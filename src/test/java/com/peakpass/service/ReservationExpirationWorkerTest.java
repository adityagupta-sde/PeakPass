package com.peakpass.service;

import com.peakpass.entity.EventInventory;
import com.peakpass.entity.TicketReservation;
import com.peakpass.entity.User;
import com.peakpass.enums.ReservationStatus;
import com.peakpass.repository.TicketReservationRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ReservationExpirationWorkerTest {

    @Mock
    private TicketReservationRepository ticketReservationRepository;

    @Mock
    private RedisReservationGateway redisGateway;

    @InjectMocks
    private ReservationExpirationWorker worker;

    @Test
    void expireSingleReservation_releasesRedisOnceWhenTransitionSucceeds() {
        User user = TestDataFactory.sampleUser();
        EventInventory inventory = TestDataFactory.sampleInventory(10, 5);
        TicketReservation reservation = TestDataFactory.sampleHeldReservation(user, inventory, 2);

        when(ticketReservationRepository.transitionHeldToReleasedState(
                eq(700L), eq(ReservationStatus.EXPIRED), any())).thenReturn(1);
        when(ticketReservationRepository.findById(700L)).thenReturn(Optional.of(reservation));
        when(redisGateway.releaseTickets(
                reservation.getReservationId(), 10L, 20L, 2, ReservationStatus.EXPIRED))
                .thenReturn("RELEASED");

        boolean expired = worker.expireSingleReservation(700L);

        assertTrue(expired);
        verify(redisGateway).releaseTickets(
                reservation.getReservationId(), 10L, 20L, 2, ReservationStatus.EXPIRED);
    }

    @Test
    void expireSingleReservation_skipsRedisReleaseWhenAlreadyProcessed() {
        when(ticketReservationRepository.transitionHeldToReleasedState(
                eq(700L), eq(ReservationStatus.EXPIRED), any())).thenReturn(0);

        boolean expired = worker.expireSingleReservation(700L);

        assertFalse(expired);
        verifyNoInteractions(redisGateway);
    }
}
