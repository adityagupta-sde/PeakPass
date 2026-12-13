package com.peakpass.repository;

import com.peakpass.entity.Event;
import com.peakpass.enums.EventStatus;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

public interface EventRepository extends JpaRepository<Event, Long> {

    boolean existsByNameIgnoreCaseAndVenueIgnoreCaseAndEventDate(String name, String venue, LocalDateTime eventDate);

    List<Event> findAllByOrderByEventDateAsc();

    List<Event> findByStatusOrderByEventDateAsc(EventStatus status);

    @Query("""
            SELECT e FROM Event e
            LEFT JOIN FETCH e.host
            ORDER BY e.createdAt DESC, e.id DESC
            """)
    List<Event> findAllWithHostOrderByCreatedAtDesc();

    @Query("""
            SELECT e FROM Event e
            LEFT JOIN FETCH e.host
            WHERE e.host.id = :hostId
            ORDER BY e.createdAt DESC, e.id DESC
            """)
    List<Event> findAllByHostIdWithHostOrderByCreatedAtDesc(@Param("hostId") Long hostId);

    @Query("""
            SELECT e FROM Event e
            LEFT JOIN FETCH e.host
            WHERE e.id = :eventId
            """)
    Optional<Event> findWithHostById(@Param("eventId") Long eventId);

    long countByStatus(EventStatus status);

    long countByHostId(Long hostId);

    long countByHostIdAndStatus(Long hostId, EventStatus status);
}
