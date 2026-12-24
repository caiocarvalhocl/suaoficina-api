CREATE TABLE suppliers (
    id BIGSERIAL PRIMARY KEY,
    name VARCHAR(120) NOT NULL,
    name_key VARCHAR(240) NOT NULL,
    document VARCHAR(18) UNIQUE,
    phone VARCHAR(20),
    email VARCHAR(150),
    notes VARCHAR(500),
    active BOOLEAN NOT NULL DEFAULT TRUE,
    created_at TIMESTAMP NOT NULL,
    updated_at TIMESTAMP
);

CREATE UNIQUE INDEX uq_suppliers_active_name ON suppliers(name_key) WHERE active;

ALTER TABLE stock_movements
    ADD COLUMN supplier_id BIGINT REFERENCES suppliers(id),
    ADD COLUMN unit_cost DECIMAL(10, 2),
    ADD COLUMN invoice_number VARCHAR(60),
    ADD CONSTRAINT ck_stock_purchase_details CHECK (
        (type = 'IN' OR (supplier_id IS NULL AND unit_cost IS NULL AND invoice_number IS NULL))
        AND (unit_cost IS NULL OR unit_cost > 0)
    );

CREATE INDEX idx_stock_supplier ON stock_movements(supplier_id);
