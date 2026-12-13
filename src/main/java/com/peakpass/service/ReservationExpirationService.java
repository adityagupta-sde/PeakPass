package com.peakpass.service;

import com.peakpass.entity.TicketReservation;
import com.peakpass.enums.ReservationStatus;
import com.peakpass.exception.RedisUnavailableException;
import com.peakpass.repository.TicketReservationRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.List;

@Slf4j
@Service
@RequiredArgsConstructor
public class ReservationExpirationService {

    private final TicketReservationRepository ticketReservationRepository;
    private final ReservationExpirationWorker expirationWorker;

    @Scheduled(fixedDelayString = "${peakpass.v3.expiration-check-interval-ms:15000}")
    public void expireOverdueReservations() {
        List<TicketReservation> overdue = ticketReservationRepository
                .findExpiredHeldReservations(ReservationStatus.HELD, Instant.now());
        if (overdue.isEmpty()) {
            return;
        }

        int expiredCount = 0;
        for (TicketReservation reservation : overdue) {
            try {
                if (expirationWorker.expireSingleReservation(reservation.getId())) {
                    expiredCount++;
                }
            } catch (RedisUnavailableException ex) {
                log.warn("[V3] Deferring expiration of reservationId={} because Redis is unavailable: {}",
                        reservation.getReservationId(), ex.getMessage());
            }
        }

        if (expiredCount > 0) {
            log.info("[V3] Expiration sweep processed {}/{} overdue reservations", expiredCount, overdue.size());
        }
    }
}
