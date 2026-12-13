package com.peakpass.repository;

import com.peakpass.entity.EventInventory;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface EventInventoryRepository extends JpaRepository<EventInventory, Long> {

    Optional<EventInventory> findByEventIdAndTicketTypeId(Long eventId, Long ticketTypeId);

    @Query("""
            SELECT ei FROM EventInventory ei
            JOIN FETCH ei.event
            JOIN FETCH ei.ticketType
            WHERE ei.event.id = :eventId
              AND ei.ticketType.id = :ticketTypeId
            """)
    Optional<EventInventory> findWithDetailsByEventIdAndTicketTypeId(
            @Param("eventId") Long eventId,
            @Param("ticketTypeId") Long ticketTypeId);

    @Query("""
            SELECT ei FROM EventInventory ei
            JOIN FETCH ei.event
            JOIN FETCH ei.ticketType
            WHERE ei.event.id = :eventId
            ORDER BY ei.id ASC
            """)
    List<EventInventory> findAllByEventIdWithDetails(@Param("eventId") Long eventId);

    @Query("""
            SELECT ei FROM EventInventory ei
            JOIN FETCH ei.event
            JOIN FETCH ei.ticketType
            ORDER BY ei.id ASC
            """)
    List<EventInventory> findAllWithDetails();

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query(value = """
            UPDATE event_inventory
            SET available_quantity = available_quantity - :quantity,
                version = version + 1,
                updated_at = CURRENT_TIMESTAMP(6)
            WHERE id = :id
              AND available_quantity >= :quantity
            """, nativeQuery = true)
    int decrementAvailableQuantityAtomically(
            @Param("id") Long id,
            @Param("quantity") int quantity);

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query(value = """
            UPDATE event_inventory
            SET available_quantity = LEAST(total_quantity, available_quantity + :quantity),
                version = version + 1,
                updated_at = CURRENT_TIMESTAMP(6)
            WHERE id = :id
            """, nativeQuery = true)
    int incrementAvailableQuantityAtomically(
            @Param("id") Long id,
            @Param("quantity") int quantity);
}
