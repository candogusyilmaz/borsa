CREATE EXTENSION IF NOT EXISTS btree_gist;

ALTER TABLE market.markets
    ADD COLUMN mic varchar(4) UNIQUE CHECK (mic ~ '^[A-Z0-9]{4}$');

UPDATE market.markets SET mic = 'XIST' WHERE code = 'BIST';
UPDATE market.markets SET mic = 'XNAS' WHERE code = 'NASDAQ';
UPDATE market.markets SET mic = 'XNYS' WHERE code = 'NYSE';

ALTER TABLE market.assets
    ADD COLUMN quote_currency_code varchar(3) REFERENCES public.currencies (code),
    ADD COLUMN new_entry_enabled boolean,
    ADD COLUMN listed_from date,
    ADD COLUMN listed_until date,
    ADD CONSTRAINT uq_assets_quote_currency UNIQUE (id, quote_currency_code),
    ADD CONSTRAINT ck_assets_listing_dates CHECK (listed_until > listed_from),
    ADD CONSTRAINT ck_assets_reviewed_entry CHECK (new_entry_enabled IS NOT TRUE OR quote_currency_code IS NOT NULL);

CREATE TABLE market.asset_provider_symbols (
    provider text NOT NULL CHECK (provider <> ''),
    provider_venue text NOT NULL CHECK (provider_venue <> ''),
    provider_symbol text NOT NULL CHECK (provider_symbol <> ''),
    asset_id bigint NOT NULL,
    currency_code varchar(3) NOT NULL,
    source_unit varchar(3) NOT NULL,
    price_multiplier numeric NOT NULL,
    valid_from date NOT NULL,
    valid_to date,
    FOREIGN KEY (asset_id, currency_code) REFERENCES market.assets (id, quote_currency_code),
    CHECK (valid_to > valid_from),
    CHECK ((source_unit = currency_code AND price_multiplier = 1)
        OR (source_unit = 'GBX' AND currency_code = 'GBP' AND price_multiplier = 0.01)),
    EXCLUDE USING gist (
        provider WITH =, provider_venue WITH =, provider_symbol WITH =,
        daterange(valid_from, valid_to, '[)') WITH &&
    )
);

CREATE TABLE market.data_import_batches (
    id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    dataset text NOT NULL CHECK (dataset IN ('DAILY_CLOSE', 'MARKET_SESSIONS', 'FX_FIXINGS')),
    source text NOT NULL CHECK (source <> ''),
    source_scope text NOT NULL CHECK (source_scope <> ''),
    source_ref text NOT NULL CHECK (source_ref <> ''),
    source_sha256 varchar(64) NOT NULL CHECK (source_sha256 ~ '^[a-f0-9]{64}$'),
    retrieved_at timestamptz NOT NULL,
    first_date date NOT NULL,
    last_date date NOT NULL CHECK (last_date >= first_date),
    mapping_revision text NOT NULL CHECK (mapping_revision <> ''),
    correction_ref text,
    correction_evidence jsonb,
    CHECK ((correction_ref IS NULL) = (correction_evidence IS NULL))
);

CREATE TABLE market.market_sessions (
    market_id bigint NOT NULL REFERENCES market.markets (id),
    trading_date date NOT NULL,
    is_open boolean NOT NULL,
    opens_at timestamptz,
    closes_at timestamptz,
    calendar_ref text NOT NULL CHECK (calendar_ref <> ''),
    import_batch_id bigint NOT NULL REFERENCES market.data_import_batches (id),
    PRIMARY KEY (market_id, trading_date),
    CHECK (is_open OR (opens_at IS NULL AND closes_at IS NULL)),
    CHECK (closes_at > opens_at)
);

-- Unconstrained numeric plus precision checks rejects over-precise input instead of rounding it.
CREATE TABLE market.asset_daily_prices (
    asset_id bigint NOT NULL,
    trading_date date NOT NULL,
    currency_code varchar(3) NOT NULL,
    close_price numeric NOT NULL CHECK (close_price > 0 AND close_price < 1e20 AND scale(close_price) <= 18),
    import_batch_id bigint NOT NULL REFERENCES market.data_import_batches (id),
    PRIMARY KEY (asset_id, trading_date),
    FOREIGN KEY (asset_id, currency_code) REFERENCES market.assets (id, quote_currency_code)
);

ALTER TABLE market.asset_quotes
    ADD COLUMN observed_at timestamptz,
    ADD COLUMN received_at timestamptz,
    ADD COLUMN observation_source text,
    ADD COLUMN session_date date,
    ADD COLUMN observation_kind text CHECK (observation_kind IN ('INTRADAY', 'COMPLETED_CLOSE')),
    ADD COLUMN previous_close_date date,
    ADD CONSTRAINT ck_quotes_verified_times CHECK (received_at >= observed_at),
    ADD CONSTRAINT ck_quotes_previous_session CHECK (previous_close_date < session_date);

-- ECB quotes currency units per euro. EUR itself is an implicit identity within an accepted fixing.
CREATE TABLE public.fx_daily_fixings (
    fixing_date date PRIMARY KEY,
    base_currency_code varchar(3) NOT NULL DEFAULT 'EUR' REFERENCES public.currencies (code)
        CHECK (base_currency_code = 'EUR'),
    import_batch_id bigint NOT NULL REFERENCES market.data_import_batches (id)
);

CREATE TABLE public.fx_daily_rates (
    fixing_date date NOT NULL REFERENCES public.fx_daily_fixings (fixing_date),
    currency_code varchar(3) NOT NULL REFERENCES public.currencies (code) CHECK (currency_code <> 'EUR'),
    rate_per_eur numeric NOT NULL CHECK (rate_per_eur > 0 AND rate_per_eur < 1e20 AND scale(rate_per_eur) <= 18),
    PRIMARY KEY (fixing_date, currency_code)
);
