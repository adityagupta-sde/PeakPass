UPDATE users
SET role = 'USER'
WHERE role = 'CUSTOMER';

ALTER TABLE users
    MODIFY COLUMN role VARCHAR(30) NOT NULL DEFAULT 'USER',
    ADD COLUMN email_verified BOOLEAN NOT NULL DEFAULT FALSE,
    ADD COLUMN phone_verified BOOLEAN NOT NULL DEFAULT FALSE,
    ADD COLUMN single_admin_guard TINYINT AS (CASE WHEN role = 'ADMIN' THEN 1 ELSE NULL END) STORED,
    ADD CONSTRAINT uk_users_single_admin UNIQUE (single_admin_guard);

ALTER TABLE events
    ADD COLUMN booking_opens_at DATETIME(6) NULL;

-- Reset transient test bookings, payments, webhook events, and reservations cleanly
DELETE FROM payment_webhook_events;
DELETE FROM payments;
UPDATE ticket_reservations SET booking_id = NULL;
DELETE FROM bookings;
DELETE FROM ticket_reservations;

-- Remove automated V3 test-artifact events and tiers
DELETE FROM event_inventory
WHERE event_id IN (SELECT id FROM events WHERE name LIKE 'V3 Verify Concert%' OR name LIKE 'Benchmark-%');

DELETE FROM events
WHERE name LIKE 'V3 Verify Concert%' OR name LIKE 'Benchmark-%';

DELETE FROM ticket_types
WHERE name LIKE 'V3_%';

-- Approve any legacy pending host applications so no account stays stuck in pending review
UPDATE host_applications
SET status = 'APPROVED',
    rejection_reason = NULL,
    reviewed_at = CURRENT_TIMESTAMP(6),
    updated_at = CURRENT_TIMESTAMP(6)
WHERE status = 'PENDING';

UPDATE users u
JOIN host_applications ha ON ha.user_id = u.id
SET u.role = 'HOST'
WHERE ha.status = 'APPROVED'
  AND u.role = 'USER';

-- Ensure General Admission tier exists and all ticket types are active
INSERT IGNORE INTO ticket_types (name, description, active)
VALUES ('General Admission', 'Standard event admission pass', TRUE);

UPDATE ticket_types SET active = TRUE;

-- Update existing PeakPass Live Concert metadata cleanly without changing its venue or price
UPDATE events
SET status = 'ACTIVE',
    category = 'Music Concerts',
    banner_url = '/images/events/peakpass-live.webp',
    featured = TRUE,
    booking_opens_at = '2026-12-01 00:00:00',
    updated_at = CURRENT_TIMESTAMP(6)
WHERE id = 1;

-- Restore and publish all upcoming category events (open now with real photos)
INSERT INTO events (name, description, venue, city, event_date, booking_opens_at, status, category, banner_url, featured)
SELECT 'Arijit Singh Live in Concert',
       'Symphonic acoustic arrangements and live orchestral concert showcase.',
       'DY Patil Stadium',
       'Navi Mumbai',
       '2027-01-18 19:00:00',
       '2026-12-01 00:00:00',
       'ACTIVE',
       'Music Concerts',
       '/images/events/arijit-concert.webp',
       TRUE
WHERE NOT EXISTS (SELECT 1 FROM events WHERE LOWER(name) LIKE 'arijit singh live%');

INSERT INTO events (name, description, venue, city, event_date, booking_opens_at, status, category, banner_url, featured)
SELECT 'Bollywood Music Night',
       'High-energy Bollywood dancefloor anthems, live ensemble performance, and full arena stage production.',
       'JLN Stadium Grounds',
       'New Delhi',
       '2027-01-24 20:00:00',
       '2026-12-01 00:00:00',
       'ACTIVE',
       'Music Concerts',
       '/images/events/bollywood-night.webp',
       TRUE
WHERE NOT EXISTS (SELECT 1 FROM events WHERE LOWER(name) = 'bollywood music night');

INSERT INTO events (name, description, venue, city, event_date, booking_opens_at, status, category, banner_url, featured)
SELECT 'Sufi Music Evening',
       'An intimate evening of soulful qawwali harmonies, harmonium melodies, and contemporary Sufi poetry.',
       'Siri Fort Auditorium',
       'New Delhi',
       '2027-01-10 19:30:00',
       '2026-12-01 00:00:00',
       'ACTIVE',
       'Live Shows',
       '/images/events/sufi-evening.webp',
       TRUE
WHERE NOT EXISTS (SELECT 1 FROM events WHERE LOWER(name) = 'sufi music evening');

INSERT INTO events (name, description, venue, city, event_date, booking_opens_at, status, category, banner_url, featured)
SELECT 'Bhajan Sandhya',
       'Peaceful evening of traditional bhajans, devotional chants, and ceremonial lamp lighting.',
       'ISKCON Cultural Auditorium',
       'Bengaluru',
       '2026-12-20 18:00:00',
       '2026-12-01 00:00:00',
       'ACTIVE',
       'Bhajan & Spiritual',
       '/images/events/bhajan-sandhya.webp',
       FALSE
WHERE NOT EXISTS (SELECT 1 FROM events WHERE LOWER(name) = 'bhajan sandhya');

INSERT INTO events (name, description, venue, city, event_date, booking_opens_at, status, category, banner_url, featured)
SELECT 'Christmas Celebration',
       'Festive choir performances, artisanal winter market stalls, and evening holiday lighting for families.',
       'Phoenix Marketcity Courtyard',
       'Pune',
       '2026-12-25 16:00:00',
       '2026-12-01 00:00:00',
       'ACTIVE',
       'Christmas Celebrations',
       '/images/events/christmas-carnival.webp',
       TRUE
WHERE NOT EXISTS (SELECT 1 FROM events WHERE LOWER(name) LIKE 'christmas%');

INSERT INTO events (name, description, venue, city, event_date, booking_opens_at, status, category, banner_url, featured)
SELECT 'New Year Celebration',
       'Countdown gala with headline DJ sets, curated dining lounges, and midnight fireworks celebration.',
       'Taj Lands End Lawns',
       'Mumbai',
       '2026-12-31 21:00:00',
       '2026-12-01 00:00:00',
       'ACTIVE',
       'New Year Eve',
       '/images/events/new-year-eve.webp',
       TRUE
WHERE NOT EXISTS (SELECT 1 FROM events WHERE LOWER(name) LIKE 'new year%');

INSERT INTO events (name, description, venue, city, event_date, booking_opens_at, status, category, banner_url, featured)
SELECT 'Holi Celebration',
       'Open-air spring festival of colors with organic gulal, live dhol ensembles, and festive refreshments.',
       'Mahalaxmi Lawns',
       'Pune',
       '2027-03-04 11:00:00',
       '2026-12-01 00:00:00',
       'ACTIVE',
       'Festivals',
       '/images/events/holi-celebration.jpg',
       TRUE
WHERE NOT EXISTS (SELECT 1 FROM events WHERE LOWER(name) = 'holi celebration');

INSERT INTO events (name, description, venue, city, event_date, booking_opens_at, status, category, banner_url, featured)
SELECT 'Diwali Celebration',
       'Festival of lights cultural evening with classical lamps, folk music, and festive artisan stalls.',
       'Dilli Haat Cultural Grounds',
       'New Delhi',
       '2027-10-29 18:30:00',
       '2026-12-01 00:00:00',
       'ACTIVE',
       'Festivals',
       '/images/events/diwali-celebration.jpg',
       TRUE
WHERE NOT EXISTS (SELECT 1 FROM events WHERE LOWER(name) = 'diwali celebration');

INSERT INTO events (name, description, venue, city, event_date, booking_opens_at, status, category, banner_url, featured)
SELECT 'Stand-up Comedy Night',
       'Fresh crowd-work and razor-sharp sets from touring Indian stand-up comics.',
       'Habitat Comedy Studio',
       'Mumbai',
       '2027-01-09 20:30:00',
       '2026-12-01 00:00:00',
       'ACTIVE',
       'Comedy Shows',
       '/images/events/comedy-night.webp',
       FALSE
WHERE NOT EXISTS (SELECT 1 FROM events WHERE LOWER(name) = 'stand-up comedy night');

INSERT INTO events (name, description, venue, city, event_date, booking_opens_at, status, category, banner_url, featured)
SELECT 'Live Indie Music Festival',
       'Two-stage open-air showcase of independent bands, synth acts, and folk-fusion collectives.',
       'Mahalaxmi Racecourse',
       'Mumbai',
       '2027-01-23 15:00:00',
       '2026-12-01 00:00:00',
       'ACTIVE',
       'Festivals',
       '/images/events/indie-festival.webp',
       TRUE
WHERE NOT EXISTS (SELECT 1 FROM events WHERE LOWER(name) = 'live indie music festival');

-- Ensure every restored event has General Admission inventory starting cleanly at 20 / 20
INSERT INTO event_inventory (event_id, ticket_type_id, price, total_quantity, available_quantity, version)
SELECT e.id, tt.id,
       CASE
           WHEN LOWER(e.name) LIKE 'arijit singh%' THEN 1499.00
           WHEN LOWER(e.name) = 'bollywood music night' THEN 799.00
           WHEN LOWER(e.name) = 'sufi music evening' THEN 699.00
           WHEN LOWER(e.name) = 'bhajan sandhya' THEN 399.00
           WHEN LOWER(e.name) LIKE 'christmas%' THEN 499.00
           WHEN LOWER(e.name) LIKE 'new year%' THEN 2499.00
           WHEN LOWER(e.name) = 'holi celebration' THEN 899.00
           WHEN LOWER(e.name) = 'diwali celebration' THEN 599.00
           WHEN LOWER(e.name) = 'stand-up comedy night' THEN 599.00
           WHEN LOWER(e.name) = 'live indie music festival' THEN 1299.00
           ELSE 499.00
       END,
       20, 20, 0
FROM events e
JOIN ticket_types tt ON LOWER(tt.name) = 'general admission'
WHERE NOT EXISTS (SELECT 1 FROM event_inventory ei WHERE ei.event_id = e.id);

UPDATE event_inventory
SET total_quantity = 20,
    available_quantity = 20,
    version = version + 1,
    updated_at = CURRENT_TIMESTAMP(6);
