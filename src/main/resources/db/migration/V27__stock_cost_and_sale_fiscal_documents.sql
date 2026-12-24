ALTER TABLE stock_movements
    ADD COLUMN cost_price_before NUMERIC(10,2),
    ADD COLUMN cost_price_after NUMERIC(10,2);

ALTER TABLE fiscal_documents
    ALTER COLUMN service_order_id DROP NOT NULL,
    ADD COLUMN sale_id BIGINT REFERENCES sales(id),
    ADD CONSTRAINT ck_fiscal_documents_source CHECK (
        (service_order_id IS NOT NULL AND sale_id IS NULL)
        OR (service_order_id IS NULL AND sale_id IS NOT NULL AND type = 'NFE')
    );

CREATE INDEX idx_fiscal_documents_sale ON fiscal_documents (sale_id);
CREATE UNIQUE INDEX uq_fiscal_documents_sale_authorized ON fiscal_documents (sale_id, type)
    WHERE status = 'AUTHORIZED_SIMULATED' AND sale_id IS NOT NULL;
