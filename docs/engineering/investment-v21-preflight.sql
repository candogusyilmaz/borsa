-- Run only on a restored copy after Flyway reaches V21. Results contain financial data.
BEGIN READ ONLY;

SELECT version, type, success
FROM public.flyway_schema_history
ORDER BY installed_rank;

-- Every confirmed split adjustment must reference a supported ratio and satisfy exact decimal multiplication.
SELECT s.position_id, s.action_id, a.kind, a.old_units, a.new_units, s.quantity_before, s.quantity_after
FROM investment.position_split_adjustments s
JOIN market.asset_actions a ON a.id = s.action_id
WHERE a.kind NOT IN ('SPLIT', 'REVERSE_SPLIT')
   OR s.quantity_before * a.new_units <> s.quantity_after * a.old_units
ORDER BY s.position_id, s.action_id;

-- Date-only corporate actions cannot safely coexist with same-date executions on a confirmed position.
SELECT s.position_id, s.action_id, a.trading_date, t.id AS trade_id, t.executed_at
FROM investment.position_split_adjustments s
JOIN market.asset_actions a ON a.id = s.action_id
JOIN market.assets asset ON asset.id = a.asset_id
JOIN market.markets m ON m.id = asset.market_id
JOIN investment.trades t ON t.position_id = s.position_id
WHERE a.effective_at IS NULL
  AND (t.executed_at AT TIME ZONE m.timezone)::date = a.trading_date
ORDER BY s.position_id, s.action_id, t.id;

-- Signed executions plus confirmed split deltas should agree with post-trade quantities, anchors, and materialized balances.
WITH events AS (
    SELECT t.position_id, t.executed_at AS sort_at, 1 AS event_rank, t.id AS event_id,
           CASE WHEN t.type = 'BUY' THEN t.quantity ELSE -t.quantity END AS delta,
           t.id AS trade_id, t.post_trade_quantity,
           NULL::bigint AS action_id, NULL::numeric AS quantity_before, NULL::numeric AS quantity_after
    FROM investment.trades t
    UNION ALL
    SELECT s.position_id, coalesce(a.effective_at, a.trading_date::timestamp AT TIME ZONE m.timezone) AS sort_at,
           0 AS event_rank, a.id AS event_id, s.quantity_after - s.quantity_before AS delta,
           NULL::bigint AS trade_id, NULL::numeric AS post_trade_quantity,
           s.action_id, s.quantity_before, s.quantity_after
    FROM investment.position_split_adjustments s
    JOIN market.asset_actions a ON a.id = s.action_id
    JOIN market.assets asset ON asset.id = a.asset_id
    JOIN market.markets m ON m.id = asset.market_id
), replay AS (
    SELECT e.*,
           sum(e.delta) OVER (PARTITION BY e.position_id ORDER BY e.sort_at, e.event_rank, e.event_id ROWS UNBOUNDED PRECEDING)
               AS expected_quantity,
           row_number() OVER (PARTITION BY e.position_id ORDER BY e.sort_at DESC, e.event_rank DESC, e.event_id DESC) AS most_recent
    FROM events e
)
SELECT p.id AS position_id, r.trade_id, r.action_id, p.quantity AS current_quantity, p.cost_basis,
       r.post_trade_quantity, r.quantity_before, r.quantity_after, coalesce(r.expected_quantity, 0) AS expected_quantity
FROM investment.positions p
LEFT JOIN replay r ON r.position_id = p.id
WHERE r.expected_quantity < 0
   OR (r.trade_id IS NOT NULL AND r.post_trade_quantity IS DISTINCT FROM r.expected_quantity)
   OR (r.action_id IS NOT NULL AND (r.quantity_after <> r.expected_quantity OR r.quantity_before <> r.expected_quantity - r.delta))
   OR (coalesce(r.most_recent, 1) = 1 AND p.quantity <> coalesce(r.expected_quantity, 0))
   OR (p.quantity = 0 AND p.cost_basis <> 0)
ORDER BY p.id, r.sort_at NULLS FIRST, r.event_rank NULLS FIRST, r.event_id NULLS FIRST;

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
