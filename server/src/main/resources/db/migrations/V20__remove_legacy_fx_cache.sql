-- Both legacy columns held only the latest USD-based provider cache.
DROP FUNCTION public.convert_currency(numeric, character varying, character varying) RESTRICT;

ALTER TABLE public.currencies
    DROP COLUMN exchange_rate RESTRICT,
    DROP COLUMN exchange_rate_updated_at RESTRICT;
