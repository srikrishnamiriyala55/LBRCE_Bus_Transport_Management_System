ALTER TABLE payment
    ADD COLUMN failure_reason VARCHAR(1000) NULL,
    ADD COLUMN error_code VARCHAR(100) NULL,
    ADD COLUMN event_source VARCHAR(50) NULL;
