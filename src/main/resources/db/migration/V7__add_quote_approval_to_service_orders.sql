ALTER TABLE service_orders ADD COLUMN approved_at TIMESTAMP;
ALTER TABLE service_orders ADD COLUMN approved_by_user_id BIGINT REFERENCES users(id);
ALTER TABLE service_orders ADD COLUMN approved_total DECIMAL(10, 2);

ALTER TABLE service_orders ADD CONSTRAINT chk_service_orders_approval CHECK (
    (approved_at IS NULL AND approved_by_user_id IS NULL AND approved_total IS NULL)
    OR (approved_at IS NOT NULL AND approved_by_user_id IS NOT NULL AND approved_total IS NOT NULL)
);

ALTER TABLE service_orders ALTER COLUMN status SET DEFAULT 'QUOTE';

CREATE TABLE service_order_decisions (
    id BIGSERIAL PRIMARY KEY,
    service_order_id BIGINT NOT NULL REFERENCES service_orders(id),
    decision VARCHAR(10) NOT NULL,
    decided_by_user_id BIGINT NOT NULL REFERENCES users(id),
    decided_at TIMESTAMP NOT NULL,
    total_amount DECIMAL(10, 2) NOT NULL,
    reason VARCHAR(255),
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP
);

CREATE INDEX idx_so_decisions_order ON service_order_decisions(service_order_id);
