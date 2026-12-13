UPDATE users
SET role = 'CUSTOMER'
WHERE role = 'USER';

ALTER TABLE users
    MODIFY COLUMN role VARCHAR(30) NOT NULL DEFAULT 'CUSTOMER',
    ADD COLUMN active BOOLEAN NOT NULL DEFAULT TRUE;

CREATE TABLE host_applications (
    id BIGINT NOT NULL AUTO_INCREMENT,
    user_id BIGINT NOT NULL,
    organizer_name VARCHAR(150) NOT NULL,
    organization_name VARCHAR(200) NOT NULL,
    contact_email VARCHAR(255) NOT NULL,
    contact_phone VARCHAR(20) NOT NULL,
    website_or_social VARCHAR(300) NULL,
    bio TEXT NULL,
    status VARCHAR(30) NOT NULL DEFAULT 'PENDING',
    rejection_reason VARCHAR(500) NULL,
    reviewed_by_user_id BIGINT NULL,
    reviewed_at TIMESTAMP(6) NULL,
    created_at TIMESTAMP(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    updated_at TIMESTAMP(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
    PRIMARY KEY (id),
    CONSTRAINT fk_host_applications_user FOREIGN KEY (user_id) REFERENCES users (id) ON DELETE RESTRICT,
    CONSTRAINT fk_host_applications_reviewer FOREIGN KEY (reviewed_by_user_id) REFERENCES users (id) ON DELETE SET NULL,
    INDEX idx_host_applications_user_status (user_id, status),
    INDEX idx_host_applications_status (status)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

ALTER TABLE events
    ADD COLUMN host_id BIGINT NULL,
    ADD COLUMN city VARCHAR(100) NULL,
    ADD COLUMN rejection_reason VARCHAR(500) NULL,
    ADD COLUMN reviewed_by_user_id BIGINT NULL,
    ADD COLUMN reviewed_at TIMESTAMP(6) NULL,
    ADD CONSTRAINT fk_events_host FOREIGN KEY (host_id) REFERENCES users (id) ON DELETE SET NULL,
    ADD CONSTRAINT fk_events_reviewer FOREIGN KEY (reviewed_by_user_id) REFERENCES users (id) ON DELETE SET NULL,
    ADD INDEX idx_events_host_id (host_id),
    ADD INDEX idx_events_status_date (status, event_date);

ALTER TABLE ticket_types
    ADD COLUMN active BOOLEAN NOT NULL DEFAULT TRUE;
