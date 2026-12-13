package com.peakpass.repository;

import com.peakpass.entity.TicketReservation;
import com.peakpass.enums.ReservationStatus;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

public interface TicketReservationRepository extends JpaRepository<TicketReservation, Long> {

    @Query("""
            SELECT tr FROM TicketReservation tr
            JOIN FETCH tr.user
            JOIN FETCH tr.event
            JOIN FETCH tr.ticketType
            JOIN FETCH tr.eventInventory
            LEFT JOIN FETCH tr.booking
            WHERE tr.reservationId = :reservationId
            """)
    Optional<TicketReservation> findWithDetailsByReservationId(@Param("reservationId") String reservationId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
            SELECT tr FROM TicketReservation tr
            JOIN FETCH tr.user
            JOIN FETCH tr.event
            JOIN FETCH tr.ticketType
            JOIN FETCH tr.eventInventory
            LEFT JOIN FETCH tr.booking
            WHERE tr.reservationId = :reservationId
            """)
    Optional<TicketReservation> findByReservationIdForUpdate(@Param("reservationId") String reservationId);

    @Query("""
            SELECT tr FROM TicketReservation tr
            JOIN FETCH tr.user
            JOIN FETCH tr.event
            JOIN FETCH tr.ticketType
            JOIN FETCH tr.eventInventory
            LEFT JOIN FETCH tr.booking
            WHERE tr.user.id = :userId
              AND tr.idempotencyKey = :idempotencyKey
            """)
    Optional<TicketReservation> findWithDetailsByUserIdAndIdempotencyKey(
            @Param("userId") Long userId,
            @Param("idempotencyKey") String idempotencyKey);

    @Query("""
            SELECT tr FROM TicketReservation tr
            JOIN FETCH tr.event
            JOIN FETCH tr.ticketType
            WHERE tr.status = :status
              AND tr.expiresAt <= :now
            ORDER BY tr.expiresAt ASC
            """)
    List<TicketReservation> findExpiredHeldReservations(
            @Param("status") ReservationStatus status,
            @Param("now") Instant now);

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("""
            UPDATE TicketReservation tr
            SET tr.status = :targetStatus,
                tr.inventoryReleased = true,
                tr.updatedAt = :updatedAt
            WHERE tr.id = :id
              AND tr.status = com.peakpass.enums.ReservationStatus.HELD
              AND tr.inventoryReleased = false
            """)
    int transitionHeldToReleasedState(
            @Param("id") Long id,
            @Param("targetStatus") ReservationStatus targetStatus,
            @Param("updatedAt") Instant updatedAt);

    @Query("""
            SELECT COALESCE(SUM(tr.quantity), 0)
            FROM TicketReservation tr
            WHERE tr.event.id = :eventId
              AND tr.ticketType.id = :ticketTypeId
              AND tr.status = com.peakpass.enums.ReservationStatus.HELD
              AND tr.expiresAt > :now
            """)
    long sumActiveHeldQuantity(
            @Param("eventId") Long eventId,
            @Param("ticketTypeId") Long ticketTypeId,
            @Param("now") Instant now);

    @Query("""
            SELECT tr FROM TicketReservation tr
            JOIN FETCH tr.user
            JOIN FETCH tr.event
            JOIN FETCH tr.ticketType
            JOIN FETCH tr.eventInventory
            LEFT JOIN FETCH tr.booking
            ORDER BY tr.createdAt DESC, tr.id DESC
            """)
    List<TicketReservation> findAllWithDetailsOrderByCreatedAtDesc();

    boolean existsByEventId(Long eventId);
}
