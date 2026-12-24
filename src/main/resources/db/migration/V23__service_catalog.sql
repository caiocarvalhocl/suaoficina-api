CREATE TABLE service_catalog_items (
    id BIGSERIAL PRIMARY KEY,
    name VARCHAR(120) NOT NULL,
    name_key VARCHAR(240) NOT NULL,
    description VARCHAR(255),
    default_price DECIMAL(10, 2) NOT NULL CHECK (default_price > 0),
    active BOOLEAN NOT NULL DEFAULT TRUE,
    created_at TIMESTAMP NOT NULL,
    updated_at TIMESTAMP
);

CREATE UNIQUE INDEX uq_service_catalog_active_name ON service_catalog_items(name_key) WHERE active;

ALTER TABLE service_order_items
    ADD COLUMN service_catalog_id BIGINT REFERENCES service_catalog_items(id) ON DELETE SET NULL,
    ADD CONSTRAINT ck_service_order_catalog_type CHECK (service_catalog_id IS NULL OR type = 'SERVICE');

CREATE INDEX idx_service_order_items_catalog ON service_order_items(service_catalog_id);
