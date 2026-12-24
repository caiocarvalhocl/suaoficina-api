ALTER TABLE service_orders ADD COLUMN responsible_id BIGINT REFERENCES users(id);

CREATE INDEX idx_so_responsible ON service_orders(responsible_id);
