ALTER TABLE service_order_notifications ADD COLUMN attempts INTEGER NOT NULL DEFAULT 0;
ALTER TABLE service_order_notifications ADD COLUMN next_attempt_at TIMESTAMP;
ALTER TABLE service_order_notifications ADD COLUMN last_error VARCHAR(40);
ALTER TABLE service_order_notifications ADD COLUMN retry_body TEXT;
ALTER TABLE service_order_notifications ADD COLUMN retry_subject VARCHAR(255);
CREATE INDEX idx_order_notifications_retry ON service_order_notifications(next_attempt_at);
