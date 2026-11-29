-- Run against a restored V15 database before the market and investment schema rename.
BEGIN ISOLATION LEVEL REPEATABLE READ READ ONLY;

-- Every result here requires review before V16. Do not silently discard or merge rows.
SELECT a.id AS asset_id, a.symbol, a.type, s.instrument_id IS NOT NULL AS has_stock_row,
       c.instrument_id IS NOT NULL AS has_crypto_row
FROM instrument.instruments a
LEFT JOIN instrument.stock_instruments s ON s.instrument_id = a.id
LEFT JOIN instrument.crypto_instruments c ON c.instrument_id = a.id
WHERE (a.type = 'STOCK') <> (s.instrument_id IS NOT NULL)
   OR (a.type = 'CRYPTOCURRENCY') <> (c.instrument_id IS NOT NULL)
ORDER BY a.id;

SELECT code, array_agg(id ORDER BY id) AS market_ids
FROM instrument.markets
GROUP BY code
HAVING count(*) > 1
ORDER BY code;

SELECT mc.market_id, mc.currency_code
FROM instrument.market_currencies mc
LEFT JOIN public.currencies c ON c.code = mc.currency_code
WHERE c.id IS NULL
ORDER BY mc.market_id, mc.currency_code;

SELECT q.id AS quote_id, q.instrument_id AS asset_id, q.currency_code
FROM instrument.instrument_snapshots q
LEFT JOIN public.currencies c ON c.code = q.currency_code
WHERE c.id IS NULL
ORDER BY q.id;

SELECT user_id, role_id, count(*) AS occurrences
FROM account.user_roles
GROUP BY user_id, role_id
HAVING count(*) > 1
ORDER BY user_id, role_id;

SELECT role_id, permission_id, count(*) AS occurrences
FROM account.role_permissions
GROUP BY role_id, permission_id
HAVING count(*) > 1
ORDER BY role_id, permission_id;

COMMIT;
