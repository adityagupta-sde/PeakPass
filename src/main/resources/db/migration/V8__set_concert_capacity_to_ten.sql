UPDATE event_inventory ei
JOIN events e ON e.id = ei.event_id
LEFT JOIN (
    SELECT event_id, ticket_type_id, SUM(quantity) AS confirmed_qty
    FROM bookings
    WHERE status = 'CONFIRMED'
    GROUP BY event_id, ticket_type_id
) b ON b.event_id = ei.event_id AND b.ticket_type_id = ei.ticket_type_id
SET ei.total_quantity = 10,
    ei.available_quantity = GREATEST(0, 10 - COALESCE(b.confirmed_qty, 0)),
    ei.version = ei.version + 1,
    ei.updated_at = CURRENT_TIMESTAMP(6)
WHERE LOWER(e.name) LIKE '%concert%'
   OR LOWER(COALESCE(e.category, '')) LIKE '%concert%';
