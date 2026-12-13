package com.peakpass.repository;

import com.peakpass.entity.Booking;
import com.peakpass.enums.BookingStatus;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

public interface BookingRepository extends JpaRepository<Booking, Long> {

    @Query("""
            SELECT b FROM Booking b
            JOIN FETCH b.user
            JOIN FETCH b.event
            JOIN FETCH b.ticketType
            WHERE b.id = :id
            """)
    Optional<Booking> findDetailedById(@Param("id") Long id);

    @Query("""
            SELECT b FROM Booking b
            JOIN FETCH b.user
            JOIN FETCH b.event
            JOIN FETCH b.ticketType
            WHERE b.user.id = :userId
            ORDER BY b.createdAt DESC, b.id DESC
            """)
    List<Booking> findHistoryByUserId(@Param("userId") Long userId);

    @Query("""
            SELECT b FROM Booking b
            JOIN FETCH b.user
            JOIN FETCH b.event
            JOIN FETCH b.ticketType
            WHERE b.event.id = :eventId
            ORDER BY b.createdAt DESC, b.id DESC
            """)
    List<Booking> findHistoryByEventId(@Param("eventId") Long eventId);

    @Query("""
            SELECT b FROM Booking b
            JOIN FETCH b.user
            JOIN FETCH b.event e
            LEFT JOIN FETCH e.host
            JOIN FETCH b.ticketType
            WHERE e.host.id = :hostId
            ORDER BY b.createdAt DESC, b.id DESC
            """)
    List<Booking> findHistoryByHostId(@Param("hostId") Long hostId);

    @Query("""
            SELECT b FROM Booking b
            JOIN FETCH b.user
            JOIN FETCH b.event e
            LEFT JOIN FETCH e.host
            JOIN FETCH b.ticketType
            ORDER BY b.createdAt DESC, b.id DESC
            """)
    List<Booking> findAllHistory();

    long countByStatus(BookingStatus status);

    boolean existsByEventId(Long eventId);

    @Query("""
            SELECT b FROM Booking b
            JOIN FETCH b.user
            JOIN FETCH b.event e
            LEFT JOIN FETCH e.host
            JOIN FETCH b.ticketType
            WHERE b.ticketVerificationToken = :token
            """)
    Optional<Booking> findDetailedByTicketVerificationToken(@Param("token") String token);

    @Query("""
            SELECT b FROM Booking b
            JOIN FETCH b.user
            JOIN FETCH b.event e
            LEFT JOIN FETCH e.host
            JOIN FETCH b.ticketType
            WHERE b.entryCode = :entryCode
            """)
    Optional<Booking> findDetailedByEntryCode(@Param("entryCode") String entryCode);

    @Query("""
            SELECT COALESCE(SUM(b.quantity), 0)
            FROM Booking b
            WHERE b.event.id = :eventId
              AND b.ticketType.id = :ticketTypeId
              AND b.status = com.peakpass.enums.BookingStatus.CONFIRMED
            """)
    long sumConfirmedQuantity(
            @Param("eventId") Long eventId,
            @Param("ticketTypeId") Long ticketTypeId);

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("""
            UPDATE Booking b
            SET b.entryUsed = true,
                b.entryUsedAt = :usedAt,
                b.entryVerifiedByUserId = :verifiedByUserId,
                b.updatedAt = :usedAt
            WHERE b.id = :id
              AND b.status = com.peakpass.enums.BookingStatus.CONFIRMED
              AND b.entryUsed = false
            """)
    int markEntryUsedAtomically(
            @Param("id") Long id,
            @Param("usedAt") Instant usedAt,
            @Param("verifiedByUserId") Long verifiedByUserId);
}
