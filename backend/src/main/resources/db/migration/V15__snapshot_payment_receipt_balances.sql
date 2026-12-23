ALTER TABLE payment
    ADD COLUMN receipt_total_fee BIGINT NULL,
    ADD COLUMN receipt_paid_to_date BIGINT NULL;
