package com.peakpass.repository;

import com.peakpass.entity.Payment;
import com.peakpass.enums.PaymentStatus;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

public interface PaymentRepository extends JpaRepository<Payment, Long> {

    @Query("""
            SELECT p FROM Payment p
            JOIN FETCH p.user
            LEFT JOIN FETCH p.booking
            WHERE p.razorpayOrderId = :orderId
            """)
    Optional<Payment> findWithDetailsByRazorpayOrderId(@Param("orderId") String orderId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
            SELECT p FROM Payment p
            JOIN FETCH p.user
            LEFT JOIN FETCH p.booking
            WHERE p.razorpayOrderId = :orderId
            """)
    Optional<Payment> findByRazorpayOrderIdForUpdate(@Param("orderId") String orderId);

    @Query("""
            SELECT p FROM Payment p
            JOIN FETCH p.user
            LEFT JOIN FETCH p.booking
            WHERE p.reservationId = :reservationId
              AND p.status IN :statuses
            ORDER BY p.createdAt DESC, p.id DESC
            """)
    List<Payment> findByReservationIdAndStatusIn(
            @Param("reservationId") String reservationId,
            @Param("statuses") List<PaymentStatus> statuses);

    @Query("""
            SELECT p FROM Payment p
            JOIN FETCH p.user
            LEFT JOIN FETCH p.booking
            WHERE p.reservationId = :reservationId
            ORDER BY p.createdAt DESC, p.id DESC
            """)
    List<Payment> findAllByReservationIdOrderByCreatedAtDesc(@Param("reservationId") String reservationId);

    @Query("""
            SELECT p FROM Payment p
            JOIN FETCH p.user
            LEFT JOIN FETCH p.booking
            WHERE p.reservationId = :reservationId
              AND p.idempotencyKey = :idempotencyKey
            """)
    Optional<Payment> findByReservationIdAndIdempotencyKey(
            @Param("reservationId") String reservationId,
            @Param("idempotencyKey") String idempotencyKey);

    @Query("""
            SELECT p FROM Payment p
            JOIN FETCH p.user
            LEFT JOIN FETCH p.booking
            WHERE p.id = :paymentId
            """)
    Optional<Payment> findWithDetailsById(@Param("paymentId") Long paymentId);

    @Query("""
            SELECT p FROM Payment p
            JOIN FETCH p.user
            LEFT JOIN FETCH p.booking
            ORDER BY p.createdAt DESC, p.id DESC
            """)
    List<Payment> findAllWithDetailsOrderByCreatedAtDesc();

    @Query("""
            SELECT p FROM Payment p
            JOIN FETCH p.user
            LEFT JOIN FETCH p.booking
            WHERE p.status = :status
            ORDER BY p.createdAt DESC, p.id DESC
            """)
    List<Payment> findByStatusWithDetailsOrderByCreatedAtDesc(@Param("status") PaymentStatus status);

    @Query("""
            SELECT p FROM Payment p
            JOIN FETCH p.user
            LEFT JOIN FETCH p.booking b
            WHERE b.id IN :bookingIds
            """)
    List<Payment> findByBookingIdIn(@Param("bookingIds") List<Long> bookingIds);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
            SELECT p FROM Payment p
            JOIN FETCH p.user
            LEFT JOIN FETCH p.booking b
            WHERE b.id = :bookingId
            """)
    Optional<Payment> findByBookingIdForUpdate(@Param("bookingId") Long bookingId);

    @Query("""
            SELECT p FROM Payment p
            JOIN FETCH p.user
            JOIN FETCH p.booking b
            WHERE b.id = :bookingId
            """)
    Optional<Payment> findWithDetailsByBookingId(@Param("bookingId") Long bookingId);

    @Query("""
            SELECT p FROM Payment p
            JOIN FETCH p.user
            JOIN FETCH p.booking b
            WHERE p.status = com.peakpass.enums.PaymentStatus.REFUND_REQUIRED
              AND b.status = com.peakpass.enums.BookingStatus.CANCELLED
              AND p.refundAttempts < 10
              AND COALESCE(b.cancelledAt, p.updatedAt) >= :since
            """)
    List<Payment> findRetryEligibleCancellationRefunds(@Param("since") Instant since);

    long countByStatus(PaymentStatus status);
}
