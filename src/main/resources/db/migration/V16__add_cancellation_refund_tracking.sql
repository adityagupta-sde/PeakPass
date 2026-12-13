ALTER TABLE bookings
    ADD COLUMN cancelled_at TIMESTAMP(6) NULL,
    ADD COLUMN cancellation_reason VARCHAR(500) NULL;

ALTER TABLE payments
    ADD COLUMN razorpay_refund_id VARCHAR(100) NULL,
    ADD COLUMN refund_status VARCHAR(30) NOT NULL DEFAULT 'NONE',
    ADD COLUMN refund_failure_reason VARCHAR(500) NULL,
    ADD COLUMN refund_initiated_at TIMESTAMP(6) NULL,
    ADD COLUMN refund_attempts INT NOT NULL DEFAULT 0,
    ADD INDEX idx_payments_refund_status (refund_status);

UPDATE payments
SET refund_status = 'PROCESSED',
    refund_initiated_at = COALESCE(refunded_at, updated_at)
WHERE status = 'REFUNDED'
  AND refund_status = 'NONE';
