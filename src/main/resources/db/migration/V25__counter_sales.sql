CREATE TABLE sales (
    id BIGSERIAL PRIMARY KEY,
    status VARCHAR(20) NOT NULL CHECK (status IN ('COMPLETED', 'CANCELLED')),
    client_id BIGINT REFERENCES clients(id),
    customer_name VARCHAR(120),
    discount_amount DECIMAL(19,2) NOT NULL CHECK (discount_amount >= 0),
    subtotal_amount DECIMAL(19,2) NOT NULL,
    total_amount DECIMAL(19,2) NOT NULL CHECK (total_amount > 0),
    notes VARCHAR(500),
    user_id BIGINT NOT NULL REFERENCES users(id),
    created_at TIMESTAMP NOT NULL,
    cancelled_at TIMESTAMP,
    cancelled_by_id BIGINT REFERENCES users(id),
    cancellation_reason VARCHAR(255),
    idempotency_key VARCHAR(64),
    request_hash VARCHAR(64),
    UNIQUE (user_id, idempotency_key),
    CHECK (total_amount = subtotal_amount - discount_amount)
);

CREATE INDEX idx_sales_created_at ON sales(created_at);
CREATE INDEX idx_sales_client ON sales(client_id);
CREATE INDEX idx_sales_cancelled_by ON sales(cancelled_by_id);

CREATE TABLE sale_items (
    id BIGSERIAL PRIMARY KEY,
    sale_id BIGINT NOT NULL REFERENCES sales(id),
    product_id BIGINT NOT NULL REFERENCES products(id),
    description VARCHAR(150) NOT NULL,
    unit_price DECIMAL(10,2) NOT NULL CHECK (unit_price >= 0),
    quantity INTEGER NOT NULL CHECK (quantity BETWEEN 1 AND 1000000),
    line_total DECIMAL(19,2) NOT NULL CHECK (line_total = unit_price * quantity)
);

CREATE INDEX idx_sale_items_sale ON sale_items(sale_id);
CREATE INDEX idx_sale_items_product ON sale_items(product_id);

CREATE TABLE sale_payments (
    id BIGSERIAL PRIMARY KEY,
    sale_id BIGINT NOT NULL REFERENCES sales(id),
    method VARCHAR(20) NOT NULL CHECK (method IN ('CASH', 'PIX', 'CREDIT_CARD', 'DEBIT_CARD')),
    amount DECIMAL(19,2) NOT NULL CHECK (amount > 0),
    paid_at TIMESTAMP NOT NULL,
    reversed_at TIMESTAMP,
    reversal_reason VARCHAR(255)
);

CREATE INDEX idx_sale_payments_sale ON sale_payments(sale_id);
CREATE INDEX idx_sale_payments_paid_at ON sale_payments(paid_at) WHERE reversed_at IS NULL;
CREATE INDEX idx_sale_payments_reversed_at ON sale_payments(reversed_at) WHERE reversed_at IS NOT NULL;

ALTER TABLE stock_movements ADD COLUMN sale_id BIGINT REFERENCES sales(id);
CREATE INDEX idx_stock_movements_sale ON stock_movements(sale_id);
