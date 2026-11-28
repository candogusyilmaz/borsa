-- Validate existing facts and projections before deploying. Keep financial repairs out of this migration.
ALTER TABLE portfolio.positions
    ALTER COLUMN instrument_id SET NOT NULL,
    ALTER COLUMN total TYPE numeric(38,18),
    ALTER COLUMN total DROP DEFAULT,
    ALTER COLUMN currency_code DROP DEFAULT,
    ADD CONSTRAINT uq_positions_portfolio_instrument_currency UNIQUE (portfolio_id, instrument_id, currency_code),
    ADD CONSTRAINT fk_positions_currency_code FOREIGN KEY (currency_code) REFERENCES public.currencies (code),
    ADD CONSTRAINT ck_positions_balance CHECK (
        quantity >= 0 AND quantity < 'Infinity'::numeric
        AND total >= 0 AND total < 'Infinity'::numeric
        AND (quantity > 0 OR total = 0)
    );

ALTER TABLE portfolio.transactions
    ALTER COLUMN new_quantity DROP DEFAULT,
    ALTER COLUMN new_total DROP DEFAULT,
    ADD CONSTRAINT ck_transactions_execution CHECK (
        quantity > 0 AND quantity < 'Infinity'::numeric
        AND price > 0 AND price < 'Infinity'::numeric
        AND commission >= 0 AND commission < 'Infinity'::numeric
    ),
    ADD CONSTRAINT ck_transactions_post_trade_balance CHECK (
        new_quantity >= 0 AND new_quantity < 'Infinity'::numeric
        AND new_total >= 0 AND new_total < 'Infinity'::numeric
        AND (new_quantity > 0 OR new_total = 0)
    );

-- A ratio can be undefined or much larger than the underlying monetary amounts.
ALTER TABLE portfolio.transaction_performance
    ALTER COLUMN return_percentage TYPE numeric,
    ALTER COLUMN return_percentage DROP NOT NULL,
    ALTER COLUMN performance_category DROP NOT NULL;

CREATE INDEX idx_transactions_position_execution_order ON portfolio.transactions (position_id, action_date, id);
