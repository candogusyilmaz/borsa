-- Run only on a restored copy after Flyway reaches V17. Results contain financial data.
BEGIN READ ONLY;

SELECT version, type, success
FROM public.flyway_schema_history
ORDER BY installed_rank;

-- Signed execution quantities should agree with every post-trade quantity and the materialized quantity.
WITH replay AS (
    SELECT t.id, t.position_id, t.post_trade_quantity,
           sum(CASE WHEN t.type = 'BUY' THEN t.quantity ELSE -t.quantity END)
                OVER (PARTITION BY t.position_id ORDER BY t.executed_at, t.id ROWS UNBOUNDED PRECEDING) AS expected_quantity,
           row_number() OVER (PARTITION BY t.position_id ORDER BY t.executed_at DESC, t.id DESC) AS most_recent
    FROM investment.trades t
)
SELECT p.id AS position_id, r.id AS trade_id, p.quantity AS current_quantity, p.cost_basis,
       r.post_trade_quantity, coalesce(r.expected_quantity, 0) AS expected_quantity
FROM investment.positions p
LEFT JOIN replay r ON r.position_id = p.id
WHERE r.expected_quantity < 0 OR r.post_trade_quantity IS DISTINCT FROM r.expected_quantity
   OR (coalesce(r.most_recent, 1) = 1 AND p.quantity <> coalesce(r.expected_quantity, 0))
   OR (p.quantity = 0 AND p.cost_basis <> 0)
ORDER BY p.id, r.id;

SELECT id AS trade_id, position_id, executed_at, commission, realized_profit
FROM investment.trades
WHERE commission <> 0 OR (type = 'SELL' AND realized_profit IS NULL)
   OR (type = 'BUY' AND realized_profit IS NOT NULL)
ORDER BY position_id, executed_at, id;

SELECT position_id, executed_at, array_agg(id ORDER BY id) AS execution_ids
FROM investment.trades
GROUP BY position_id, executed_at
HAVING count(*) > 1
ORDER BY position_id, executed_at;

ROLLBACK;
