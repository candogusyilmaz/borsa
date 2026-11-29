-- Confirm that flattening preserves every subtype association and ISIN.
DO $audit$
BEGIN
    IF EXISTS (
        SELECT 1
        FROM instrument.instruments a
        LEFT JOIN instrument.stock_instruments s ON s.instrument_id = a.id
        LEFT JOIN instrument.crypto_instruments c ON c.instrument_id = a.id
        WHERE (a.type = 'STOCK') <> (s.instrument_id IS NOT NULL)
           OR (a.type = 'CRYPTOCURRENCY') <> (c.instrument_id IS NOT NULL)
    ) THEN
        RAISE EXCEPTION 'Asset subtype rows do not match their asset types. Review the V16 preflight.';
    END IF;
END
$audit$;

ALTER SCHEMA instrument RENAME TO market;
ALTER SCHEMA portfolio RENAME TO investment;

ALTER TYPE public.instrument_type RENAME TO asset_type;

ALTER TABLE market.instruments RENAME TO assets;
ALTER TABLE market.assets ADD COLUMN isin varchar(12);

UPDATE market.assets a
SET isin = s.isin
FROM market.stock_instruments s
WHERE s.instrument_id = a.id AND s.isin IS NOT NULL;

DROP TABLE market.stock_instruments;
DROP TABLE market.crypto_instruments;

ALTER INDEX market.idx_instruments_market RENAME TO idx_assets_market;
ALTER INDEX market.idx_instruments_symbol RENAME TO idx_assets_symbol;
ALTER INDEX market.idx_instruments_type RENAME TO idx_assets_type;

ALTER TABLE market.instrument_snapshots RENAME TO asset_quotes;
ALTER TABLE market.asset_quotes RENAME COLUMN instrument_id TO asset_id;
ALTER TABLE market.asset_quotes RENAME CONSTRAINT uq_instrument_currency TO uq_asset_quote_currency;

ALTER TABLE investment.positions RENAME COLUMN instrument_id TO asset_id;
ALTER TABLE investment.positions RENAME COLUMN total TO cost_basis;
ALTER TABLE investment.positions RENAME CONSTRAINT uq_positions_portfolio_instrument_currency TO uq_positions_portfolio_asset_currency;

ALTER TABLE investment.transactions RENAME TO trades;
ALTER TABLE investment.trades RENAME COLUMN action_date TO executed_at;
ALTER TABLE investment.trades RENAME COLUMN created_at TO recorded_at;
ALTER TABLE investment.trades RENAME COLUMN new_quantity TO post_trade_quantity;
ALTER TABLE investment.trades RENAME COLUMN new_total TO post_trade_cost_basis;
ALTER TABLE investment.trades RENAME CONSTRAINT ck_transactions_execution TO ck_trades_execution;
ALTER TABLE investment.trades RENAME CONSTRAINT ck_transactions_post_trade_balance TO ck_trades_post_trade_balance;

ALTER INDEX investment.idx_transactions_action_date RENAME TO idx_trades_executed_at;
ALTER INDEX investment.idx_transactions_position_execution_order RENAME TO idx_trades_position_execution_order;

-- Keep one copy of each identical index. The wider trade index also covers position_id.
DROP INDEX investment.idx_holdings_portfolio_id;
DROP INDEX investment.idx_portfolio_user_id;
DROP INDEX investment.idx_transactions_position_id;

ALTER TABLE market.markets ADD CONSTRAINT uq_markets_code UNIQUE (code);
ALTER TABLE market.market_currencies ADD CONSTRAINT fk_market_currencies_code FOREIGN KEY (currency_code) REFERENCES public.currencies (code);
ALTER TABLE market.asset_quotes ADD CONSTRAINT fk_asset_quotes_currency_code FOREIGN KEY (currency_code) REFERENCES public.currencies (code);
ALTER TABLE account.user_roles ADD CONSTRAINT uq_user_roles_user_role UNIQUE (user_id, role_id);
ALTER TABLE account.role_permissions ADD CONSTRAINT uq_role_permissions_role_permission UNIQUE (role_id, permission_id);
