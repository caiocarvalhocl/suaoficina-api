CREATE TABLE payments (
    id BIGSERIAL PRIMARY KEY,
    service_order_id BIGINT NOT NULL REFERENCES service_orders(id),
    amount DECIMAL(10, 2) NOT NULL CHECK (amount > 0),
    method VARCHAR(10) NOT NULL,
    paid_at TIMESTAMP NOT NULL,
    user_id BIGINT NOT NULL REFERENCES users(id),
    reversed_at TIMESTAMP,
    reversed_by_user_id BIGINT REFERENCES users(id),
    reversal_reason VARCHAR(255),
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP,
    CONSTRAINT chk_payments_reversal CHECK (
        (reversed_at IS NULL AND reversed_by_user_id IS NULL AND reversal_reason IS NULL)
        OR (reversed_at IS NOT NULL AND reversed_by_user_id IS NOT NULL AND reversal_reason IS NOT NULL)
    )
);

CREATE INDEX idx_payments_order ON payments(service_order_id);
