package com.peakpass.service;

import com.peakpass.entity.TicketReservation;
import com.peakpass.enums.ReservationStatus;
import com.peakpass.repository.TicketReservationRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;

@Slf4j
@Service
@RequiredArgsConstructor
public class ReservationExpirationWorker {

    private final TicketReservationRepository ticketReservationRepository;
    private final RedisReservationGateway redisGateway;

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public boolean expireSingleReservation(Long reservationPkId) {
        int updated = ticketReservationRepository.transitionHeldToReleasedState(
                reservationPkId, ReservationStatus.EXPIRED, Instant.now());
        if (updated == 0) {
            return false;
        }

        TicketReservation reservation = ticketReservationRepository.findById(reservationPkId)
                .orElseThrow(() -> new IllegalStateException("Reservation missing after update: " + reservationPkId));

        String releaseResult = redisGateway.releaseTickets(
                reservation.getReservationId(),
                reservation.getEvent().getId(),
                reservation.getTicketType().getId(),
                reservation.getQuantity(),
                ReservationStatus.EXPIRED
        );

        log.info("[V3] Expired reservationId={}, quantity={}, redisReleaseResult={}",
                reservation.getReservationId(), reservation.getQuantity(), releaseResult);
        return true;
    }

    public boolean expireHeldReservationInCurrentTransaction(TicketReservation reservation) {
        String releaseResult = redisGateway.releaseTickets(
                reservation.getReservationId(),
                reservation.getEvent().getId(),
                reservation.getTicketType().getId(),
                reservation.getQuantity(),
                ReservationStatus.EXPIRED
        );
        int updated = ticketReservationRepository.transitionHeldToReleasedState(
                reservation.getId(), ReservationStatus.EXPIRED, Instant.now());
        if (updated == 0) {
            return false;
        }

        log.info("[V3] Expired reservationId={}, quantity={}, redisReleaseResult={}",
                reservation.getReservationId(), reservation.getQuantity(), releaseResult);
        return true;
    }
}
