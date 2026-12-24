ALTER TABLE payments ADD COLUMN idempotency_key VARCHAR(64);

CREATE UNIQUE INDEX ux_payments_order_idempotency_key
    ON payments (service_order_id, idempotency_key)
    WHERE idempotency_key IS NOT NULL;
