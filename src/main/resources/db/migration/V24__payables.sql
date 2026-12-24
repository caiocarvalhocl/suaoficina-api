CREATE TABLE payables (
    id BIGSERIAL PRIMARY KEY,
    description VARCHAR(160) NOT NULL,
    supplier_id BIGINT REFERENCES suppliers(id),
    amount DECIMAL(10,2) NOT NULL CHECK (amount > 0),
    due_date DATE NOT NULL,
    status VARCHAR(20) NOT NULL CHECK (status IN ('OPEN', 'PAID', 'CANCELLED')),
    paid_at TIMESTAMP,
    paid_amount DECIMAL(10,2) CHECK (paid_amount > 0),
    payment_method VARCHAR(20) CHECK (payment_method IN ('CASH', 'PIX', 'CREDIT_CARD', 'DEBIT_CARD')),
    notes VARCHAR(500),
    invoice_number VARCHAR(60),
    cancellation_reason VARCHAR(500),
    user_id BIGINT NOT NULL REFERENCES users(id),
    created_at TIMESTAMP NOT NULL,
    updated_at TIMESTAMP,
    CONSTRAINT ck_payable_payment CHECK (
        (status = 'PAID' AND paid_at IS NOT NULL AND paid_amount IS NOT NULL AND payment_method IS NOT NULL)
        OR (status <> 'PAID' AND paid_at IS NULL AND paid_amount IS NULL AND payment_method IS NULL)
    )
);

CREATE INDEX idx_payables_status_due_date ON payables(status, due_date);
CREATE INDEX idx_payables_supplier ON payables(supplier_id);
CREATE INDEX idx_payables_paid_at ON payables(paid_at);
CREATE INDEX idx_payables_user ON payables(user_id);
CREATE INDEX idx_payments_active_paid_at ON payments(paid_at) WHERE reversed_at IS NULL;
CREATE INDEX idx_payments_reversed_at ON payments(reversed_at) WHERE reversed_at IS NOT NULL;
