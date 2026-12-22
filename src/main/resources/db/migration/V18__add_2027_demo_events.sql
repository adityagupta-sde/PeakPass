INSERT IGNORE INTO ticket_types (name, description, active)
VALUES ('General Admission', 'Standard event admission pass', TRUE);

INSERT INTO events (name, description, venue, city, event_date, booking_opens_at, status, category, banner_url, featured)
SELECT 'MIDNIGHT VOLTAGE 2027',
       'Experience an electrifying EDM festival featuring DJ performances, electronic music, spectacular laser shows and immersive stage production.',
       'India Expo Centre',
       'Greater Noida',
       '2027-02-27 19:00:00',
       '2026-12-01 00:00:00',
       'ACTIVE',
       'Music Concerts',
       '/images/events/midnight-voltage-2027.jpg',
       TRUE
WHERE NOT EXISTS (
    SELECT 1 FROM events WHERE LOWER(name) = 'midnight voltage 2027'
);

INSERT INTO events (name, description, venue, city, event_date, booking_opens_at, status, category, banner_url, featured)
SELECT 'COMICVERSE INDIA 2027',
       'Enter the world of anime, comics and gaming with cosplay competitions, gaming tournaments, character showcases and fan experiences.',
       'Yashobhoomi',
       'New Delhi',
       '2027-03-21 11:00:00',
       '2026-12-01 00:00:00',
       'ACTIVE',
       'Live Shows',
       '/images/events/comicverse-india-2027.jpg',
       TRUE
WHERE NOT EXISTS (
    SELECT 1 FROM events WHERE LOWER(name) = 'comicverse india 2027'
);

INSERT INTO events (name, description, venue, city, event_date, booking_opens_at, status, category, banner_url, featured)
SELECT 'BITE & BEATS 2027',
       'A lively night carnival combining India''s favourite street foods, live music, food challenges and entertainment.',
       'Noida Stadium',
       'Noida',
       '2027-04-17 17:00:00',
       '2026-12-01 00:00:00',
       'ACTIVE',
       'Festivals',
       '/images/events/bite-and-beats-2027.jpg',
       TRUE
WHERE NOT EXISTS (
    SELECT 1 FROM events WHERE LOWER(name) = 'bite & beats 2027'
);

INSERT INTO event_inventory (event_id, ticket_type_id, price, total_quantity, available_quantity, version)
SELECT e.id,
       tt.id,
       CASE
           WHEN LOWER(e.name) = 'midnight voltage 2027' THEN 1299.00
           WHEN LOWER(e.name) = 'comicverse india 2027' THEN 799.00
           ELSE 499.00
       END,
       50,
       50,
       0
FROM events e
JOIN ticket_types tt ON LOWER(tt.name) = 'general admission'
WHERE LOWER(e.name) IN (
    'midnight voltage 2027',
    'comicverse india 2027',
    'bite & beats 2027'
)
  AND NOT EXISTS (
      SELECT 1
      FROM event_inventory ei
      WHERE ei.event_id = e.id
        AND ei.ticket_type_id = tt.id
  );
