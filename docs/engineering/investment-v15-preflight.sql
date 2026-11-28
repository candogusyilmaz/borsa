BEGIN TRANSACTION ISOLATION LEVEL REPEATABLE READ READ ONLY;

SELECT portfolio_id, instrument_id, currency_code, array_agg(id ORDER BY id) AS position_ids
FROM portfolio.positions
GROUP BY portfolio_id, instrument_id, currency_code
HAVING count(*) > 1 OR instrument_id IS NULL;

SELECT p.id, p.currency_code
FROM portfolio.positions p
LEFT JOIN instrument.instruments i ON i.id = p.instrument_id
LEFT JOIN public.currencies c ON c.code = p.currency_code
LEFT JOIN instrument.market_currencies mc ON (mc.market_id, mc.currency_code) = (i.market_id, p.currency_code)
WHERE c.id IS NULL OR mc.market_id IS NULL;

SELECT id, quantity, total
FROM portfolio.positions
WHERE NOT (quantity >= 0 AND quantity < 'Infinity'::numeric
    AND total >= 0 AND total < 'Infinity'::numeric AND (quantity > 0 OR total = 0));

SELECT id, position_id, quantity, price, commission, new_quantity, new_total
FROM portfolio.transactions
WHERE NOT (quantity > 0 AND quantity < 'Infinity'::numeric
    AND price > 0 AND price < 'Infinity'::numeric AND commission = 0
    AND new_quantity >= 0 AND new_quantity < 'Infinity'::numeric
    AND new_total >= 0 AND new_total < 'Infinity'::numeric AND (new_quantity > 0 OR new_total = 0));

SELECT dp.id, dp.dashboard_id, dp.portfolio_id
FROM portfolio.dashboard_portfolios dp
JOIN portfolio.dashboards d ON d.id = dp.dashboard_id
JOIN portfolio.portfolios p ON p.id = dp.portfolio_id
WHERE d.user_id <> p.user_id;

SELECT position_id, action_date, array_agg(id ORDER BY id) AS tied_transaction_ids
FROM portfolio.transactions
GROUP BY position_id, action_date
HAVING count(*) > 1;

SELECT id, position_id, action_date, created_at
FROM portfolio.transactions
WHERE action_date > transaction_timestamp() OR NOT isfinite(action_date);

SELECT 'position_history' AS source, count(*) AS rows, min(created_at), max(created_at)
FROM portfolio.position_history
UNION ALL
SELECT 'position_daily_snapshots', count(*), min(created_at), max(created_at)
FROM portfolio.position_daily_snapshots;

-- The application stores gross value and released basis rounded to 18 places, ties away from zero.
-- Carry extra scale through SQL division so that the final round matches Java's 18-place division.
WITH RECURSIVE ordered AS (
    SELECT t.*, row_number() OVER (PARTITION BY position_id ORDER BY action_date, id) AS n
    FROM portfolio.transactions t
), replay (position_id, n, trade_id, quantity, basis, realized_profit, valid) AS (
    SELECT id, 0::bigint, NULL::bigint, 0::numeric, 0::numeric, NULL::numeric, true
    FROM portfolio.positions
    UNION ALL
    SELECT r.position_id, t.n, t.id, state.quantity, state.basis, state.profit,
           state.quantity >= 0 AND state.quantity < 1e20
               AND state.basis >= 0 AND state.basis < 1e20
               AND (state.profit IS NULL OR abs(state.profit) < 1e20)
               AND t.quantity > 0 AND t.quantity < 'Infinity'::numeric
               AND t.price > 0 AND t.price < 'Infinity'::numeric AND t.commission = 0
    FROM replay r
    JOIN ordered t ON t.position_id = r.position_id AND t.n = r.n + 1
    CROSS JOIN LATERAL (
        SELECT round(t.quantity * t.price, 18) AS gross,
               CASE WHEN t.type = 'SELL' AND t.quantity = r.quantity THEN r.basis
                    WHEN t.type = 'SELL' AND t.quantity < r.quantity
                        THEN round((r.basis * t.quantity)::numeric(110,60) / nullif(r.quantity, 0), 18)
               END AS released
    ) calc
    CROSS JOIN LATERAL (
        SELECT CASE WHEN t.type = 'BUY' THEN r.quantity + t.quantity ELSE r.quantity - t.quantity END AS quantity,
               CASE WHEN t.type = 'BUY' THEN r.basis + calc.gross ELSE r.basis - coalesce(calc.released, 0) END AS basis,
               calc.gross - calc.released AS profit
    ) state
    WHERE r.valid
), last_step AS (
    SELECT DISTINCT ON (position_id) * FROM replay ORDER BY position_id, n DESC
)
SELECT 'position' AS scope, p.id AS position_id, r.trade_id, r.valid AS replay_valid,
       p.quantity AS stored_quantity, r.quantity AS replay_quantity, p.total AS stored_basis, r.basis AS replay_basis,
       NULL::numeric AS stored_profit, NULL::numeric AS replay_profit
FROM last_step r JOIN portfolio.positions p ON p.id = r.position_id
WHERE NOT r.valid OR (p.quantity, p.total) IS DISTINCT FROM (r.quantity, r.basis)
UNION ALL
SELECT 'trade', r.position_id, r.trade_id, r.valid, t.new_quantity, r.quantity, t.new_total, r.basis, tp.profit, r.realized_profit
FROM replay r
JOIN ordered t ON t.id = r.trade_id
LEFT JOIN portfolio.transaction_performance tp ON tp.transaction_id = t.id
WHERE NOT r.valid OR (t.new_quantity, t.new_total, tp.profit) IS DISTINCT FROM (r.quantity, r.basis, r.realized_profit)
ORDER BY position_id, scope, trade_id;

ROLLBACK;
