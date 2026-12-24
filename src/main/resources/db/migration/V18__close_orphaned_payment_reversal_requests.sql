ALTER TABLE payment_reversal_requests DROP CONSTRAINT chk_payment_reversal_requests_decision;

ALTER TABLE payment_reversal_requests ADD CONSTRAINT chk_payment_reversal_requests_decision CHECK (
    (status = 'PENDING' AND decided_by_user_id IS NULL AND decided_at IS NULL AND denial_reason IS NULL)
    OR (status = 'APPROVED' AND decided_by_user_id IS NOT NULL AND decided_at IS NOT NULL AND denial_reason IS NULL)
    OR (status = 'DENIED' AND decided_at IS NOT NULL AND (
        decided_by_user_id IS NOT NULL
        OR (denial_reason IS NOT NULL AND denial_reason LIKE 'Encerrada automaticamente%')
    ))
);

UPDATE payment_reversal_requests r
SET status = 'DENIED',
    decided_at = p.reversed_at,
    denial_reason = 'Encerrada automaticamente: o pagamento foi estornado',
    updated_at = CURRENT_TIMESTAMP
FROM payments p
WHERE r.payment_id = p.id AND r.status = 'PENDING' AND p.reversed_at IS NOT NULL;
