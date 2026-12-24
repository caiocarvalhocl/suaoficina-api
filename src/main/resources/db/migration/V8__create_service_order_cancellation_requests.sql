CREATE TABLE service_order_cancellation_requests (
    id BIGSERIAL PRIMARY KEY,
    service_order_id BIGINT NOT NULL REFERENCES service_orders(id),
    reason VARCHAR(255) NOT NULL,
    requested_by_user_id BIGINT NOT NULL REFERENCES users(id),
    requested_at TIMESTAMP NOT NULL,
    status VARCHAR(10) NOT NULL DEFAULT 'PENDING',
    decided_by_user_id BIGINT REFERENCES users(id),
    decided_at TIMESTAMP,
    decision_reason VARCHAR(255),
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP,
    CONSTRAINT chk_so_cancellation_requests_status CHECK (status IN ('PENDING', 'APPROVED', 'DENIED')),
    CONSTRAINT chk_so_cancellation_requests_decision CHECK (
        (status = 'PENDING' AND decided_by_user_id IS NULL AND decided_at IS NULL AND decision_reason IS NULL)
        OR (status = 'APPROVED' AND decided_by_user_id IS NOT NULL AND decided_at IS NOT NULL)
        OR (status = 'DENIED' AND decided_at IS NOT NULL)
    )
);

CREATE INDEX idx_so_cancellation_requests_order ON service_order_cancellation_requests(service_order_id);

CREATE UNIQUE INDEX uq_so_cancellation_requests_pending
    ON service_order_cancellation_requests(service_order_id)
    WHERE status = 'PENDING';
