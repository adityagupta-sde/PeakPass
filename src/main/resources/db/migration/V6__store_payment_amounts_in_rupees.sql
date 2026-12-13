ALTER TABLE payments
    DROP CHECK chk_payments_amount,
    DROP COLUMN amount_in_paise,
    MODIFY COLUMN amount DECIMAL(10, 2) NOT NULL,
    ADD CONSTRAINT chk_payments_amount CHECK (amount >= 0);
