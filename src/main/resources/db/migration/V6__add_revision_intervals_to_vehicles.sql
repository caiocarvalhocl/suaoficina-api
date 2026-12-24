ALTER TABLE vehicles ADD COLUMN revision_interval_months INTEGER CHECK (revision_interval_months > 0);
ALTER TABLE vehicles ADD COLUMN revision_interval_km INTEGER CHECK (revision_interval_km > 0);

CREATE INDEX idx_so_vehicle_completed ON service_orders(vehicle_id, completed_at);
