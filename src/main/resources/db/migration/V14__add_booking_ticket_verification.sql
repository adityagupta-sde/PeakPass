ALTER TABLE bookings
    ADD COLUMN ticket_verification_token VARCHAR(64) NULL,
    ADD COLUMN entry_used BOOLEAN NOT NULL DEFAULT FALSE,
    ADD COLUMN entry_used_at TIMESTAMP(6) NULL,
    ADD COLUMN entry_verified_by_user_id BIGINT NULL,
    ADD CONSTRAINT uk_bookings_ticket_verification_token UNIQUE (ticket_verification_token),
    ADD CONSTRAINT fk_bookings_entry_verified_by FOREIGN KEY (entry_verified_by_user_id) REFERENCES users (id);

UPDATE bookings
SET ticket_verification_token = CONCAT('PKT.', UPPER(REPLACE(UUID(), '-', '')))
WHERE status = 'CONFIRMED'
  AND ticket_verification_token IS NULL;
