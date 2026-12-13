ALTER TABLE bookings
    ADD COLUMN entry_code VARCHAR(16) NULL AFTER ticket_verification_token,
    ADD CONSTRAINT uk_bookings_entry_code UNIQUE (entry_code);

UPDATE bookings
SET entry_code = UPPER(SUBSTR(REPLACE(UUID(), '-', ''), 1, 8))
WHERE status = 'CONFIRMED'
  AND entry_code IS NULL;

UPDATE event_inventory ei
LEFT JOIN (
    SELECT event_id, ticket_type_id, SUM(quantity) AS confirmed_qty
    FROM bookings
    WHERE status = 'CONFIRMED'
    GROUP BY event_id, ticket_type_id
) b ON b.event_id = ei.event_id AND b.ticket_type_id = ei.ticket_type_id
LEFT JOIN (
    SELECT event_id, ticket_type_id, SUM(quantity) AS held_qty
    FROM ticket_reservations
    WHERE status = 'HELD'
      AND expires_at > CURRENT_TIMESTAMP(6)
    GROUP BY event_id, ticket_type_id
) tr ON tr.event_id = ei.event_id AND tr.ticket_type_id = ei.ticket_type_id
SET ei.total_quantity = 50,
    ei.available_quantity = GREATEST(0, 50 - COALESCE(b.confirmed_qty, 0) - COALESCE(tr.held_qty, 0)),
    ei.version = ei.version + 1,
    ei.updated_at = CURRENT_TIMESTAMP(6);
