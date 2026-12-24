ALTER TABLE payments ALTER COLUMN method TYPE VARCHAR(20);

ALTER TABLE users ADD COLUMN commission_percent DECIMAL(5, 2);
ALTER TABLE users ADD CONSTRAINT chk_users_commission CHECK (commission_percent IS NULL OR (role = 'MECANICO' AND commission_percent BETWEEN 0 AND 100));

ALTER TABLE service_orders ADD COLUMN reported_problem VARCHAR(1000);
ALTER TABLE service_orders ADD COLUMN fuel_level VARCHAR(20);
ALTER TABLE service_orders ADD COLUMN accessories VARCHAR(255);
ALTER TABLE service_orders ADD COLUMN expected_delivery_at TIMESTAMP;
ALTER TABLE service_orders ADD COLUMN warranty_days INTEGER CHECK (warranty_days BETWEEN 0 AND 3650);
ALTER TABLE service_orders ADD COLUMN warranty_terms VARCHAR(1000);
ALTER TABLE service_orders ADD COLUMN commission_percent DECIMAL(5, 2);
ALTER TABLE service_orders ADD COLUMN commission_snapshotted BOOLEAN NOT NULL DEFAULT FALSE;
