ALTER TABLE email_verification_tokens
    ADD COLUMN attempt_count INT NOT NULL DEFAULT 0 AFTER expires_at,
    ADD COLUMN max_attempts INT NOT NULL DEFAULT 5 AFTER attempt_count;
