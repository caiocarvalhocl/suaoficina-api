ALTER TABLE users ADD COLUMN can_reverse_payments BOOLEAN NOT NULL DEFAULT FALSE;

CREATE TABLE payment_reversal_requests (
    id BIGSERIAL PRIMARY KEY,
    payment_id BIGINT NOT NULL REFERENCES payments(id),
    requested_by_user_id BIGINT NOT NULL REFERENCES users(id),
    reason VARCHAR(255) NOT NULL,
    status VARCHAR(20) NOT NULL DEFAULT 'PENDING',
    requested_at TIMESTAMP NOT NULL,
    decided_by_user_id BIGINT REFERENCES users(id),
    decided_at TIMESTAMP,
    denial_reason VARCHAR(255),
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP,
    CONSTRAINT chk_payment_reversal_requests_status CHECK (status IN ('PENDING', 'APPROVED', 'DENIED')),
    CONSTRAINT chk_payment_reversal_requests_decision CHECK (
        (status = 'PENDING' AND decided_by_user_id IS NULL AND decided_at IS NULL AND denial_reason IS NULL)
        OR (status = 'APPROVED' AND decided_by_user_id IS NOT NULL AND decided_at IS NOT NULL AND denial_reason IS NULL)
        OR (status = 'DENIED' AND decided_by_user_id IS NOT NULL AND decided_at IS NOT NULL)
    )
);

CREATE INDEX idx_payment_reversal_requests_payment ON payment_reversal_requests(payment_id);

CREATE UNIQUE INDEX uq_payment_reversal_requests_pending
    ON payment_reversal_requests(payment_id)
    WHERE status = 'PENDING';
