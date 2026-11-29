-- Copy the existing projection verbatim, including its original creation time.
-- Replay continues to update projections only when a trade is created or undone.
ALTER TABLE investment.trades
    ADD COLUMN realized_profit numeric(38,18),
    ADD COLUMN realized_return_percentage numeric,
    ADD COLUMN performance_category varchar(255),
    ADD COLUMN performance_created_at timestamptz(6),
    ADD CONSTRAINT ck_trades_performance_category CHECK (performance_category IN ('EXCELLENT', 'GOOD', 'MODERATE', 'POOR')),
    ADD CONSTRAINT ck_trades_performance_presence CHECK (
        (realized_profit IS NOT NULL AND performance_created_at IS NOT NULL)
        OR (realized_profit IS NULL AND performance_created_at IS NULL
            AND realized_return_percentage IS NULL AND performance_category IS NULL)
    );

UPDATE investment.trades t
SET realized_profit = p.profit,
    realized_return_percentage = p.return_percentage,
    performance_category = p.performance_category,
    performance_created_at = p.created_at
FROM investment.transaction_performance p
WHERE p.transaction_id = t.id;

DROP TABLE investment.transaction_performance;
