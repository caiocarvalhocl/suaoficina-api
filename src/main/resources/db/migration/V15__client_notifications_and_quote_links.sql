ALTER TABLE clients ADD COLUMN email_notifications BOOLEAN NOT NULL DEFAULT TRUE;
ALTER TABLE service_order_decisions ALTER COLUMN decided_by_user_id DROP NOT NULL;
ALTER TABLE service_order_decisions ADD COLUMN channel VARCHAR(5) NOT NULL DEFAULT 'STAFF';
ALTER TABLE service_order_decisions ADD CONSTRAINT chk_service_order_decisions_channel CHECK (
    (channel = 'STAFF' AND decided_by_user_id IS NOT NULL)
    OR (channel = 'LINK' AND decided_by_user_id IS NULL)
);
ALTER TABLE service_orders DROP CONSTRAINT chk_service_orders_approval;
ALTER TABLE service_orders ADD CONSTRAINT chk_service_orders_approval CHECK (
    (approved_at IS NULL AND approved_by_user_id IS NULL AND approved_total IS NULL)
    OR (approved_at IS NOT NULL AND approved_total IS NOT NULL)
);
CREATE TABLE service_order_notifications (
    id BIGSERIAL PRIMARY KEY,
    service_order_id BIGINT NOT NULL REFERENCES service_orders(id) ON DELETE CASCADE,
    type VARCHAR(30) NOT NULL,
    status VARCHAR(10) NOT NULL,
    sent_at TIMESTAMP,
    created_at TIMESTAMP NOT NULL,
    CONSTRAINT chk_order_notification_status CHECK (status IN ('SENT', 'FAILED', 'SKIPPED')),
    CONSTRAINT chk_order_notification_type CHECK (type IN ('ORDER_COMPLETED', 'QUOTE_SENT'))
);
CREATE INDEX idx_order_notifications ON service_order_notifications(service_order_id, type, status, sent_at);
CREATE TABLE quote_links (
    id BIGSERIAL PRIMARY KEY,
    service_order_id BIGINT NOT NULL REFERENCES service_orders(id) ON DELETE CASCADE,
    token_hash VARCHAR(64) UNIQUE NOT NULL,
    created_by_user_id BIGINT NOT NULL REFERENCES users(id),
    created_at TIMESTAMP NOT NULL,
    expires_at TIMESTAMP NOT NULL,
    decided_at TIMESTAMP,
    revoked_at TIMESTAMP,
    decision VARCHAR(10),
    snapshot TEXT NOT NULL,
    CONSTRAINT chk_quote_link_decision CHECK (
        (decision IS NULL AND decided_at IS NULL) OR
        (decision IS NOT NULL AND decision IN ('APPROVED', 'REJECTED') AND decided_at IS NOT NULL AND revoked_at IS NULL)
    )
);
CREATE INDEX idx_quote_links_order ON quote_links(service_order_id, id);
CREATE INDEX idx_quote_links_expiry ON quote_links(expires_at);
