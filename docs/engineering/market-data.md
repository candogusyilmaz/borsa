# Market data and recovery

## Application behavior

- The Java application synchronizes latest quotes for known BIST listings through TradingView and Sabah. These feeds do not supply the verified closing cutoff and comparable marks required for personal session P&L. They do not backfill the raw BIST close archive.
- Daily closing-price synchronization (`dev.canverse.stocks.market.daily`, configured under `app.market-data.daily-sync`) is separate from current quotes and disabled by default. When enabled, Java checks reviewed open sessions in `market.market_sessions`, fetches finalized daily observations from the independent `market-collector` REST API (`/{market}/daily-prices?date=YYYY-MM-DD`), resolves date-effective provider symbols in `market.asset_provider_symbols`, verifies cohort completeness and exact decimal bounds, and persists accepted sessions atomically into `market.data_import_batches` and `market.asset_daily_prices`. Missed eligible sessions are recovered most-recent-first on subsequent runs so earlier unresolved dates cannot starve newer ones, repeated identical imports are no-ops, and conflicting historical prices are rejected without overwriting stored rows.
- ECB is the FX source. The scheduler fills gaps from the official recent 90-day XML at 17:10 and 18:10 Europe/Berlin on TARGET publication days. Reports use the applicable expected fixing and both currency legs from that fixing. The full ECB history comes from the retained archive. See [valuation and coverage](dashboard-backend-requirements.md).
- The catalog separates listing identity, entry eligibility and dated provider aliases. Verify the venue, security continuity, quote currency and source unit before mapping a provider code. An approved same-security rename can keep the existing asset ID. Ticker reuse, successor issuers, distinct venues and share classes require separate identities. Numeric asset IDs belong to the database that assigned them. Reconcile identities against the target database before loading data that could affect existing positions.
- Historical valuation uses official raw closing prices in the listing's canonical quote currency, verified sessions, ECB fixings, and share-unit evidence from corporate actions. Keep raw and adjusted series distinct. A missing archive, blank close, suspension, or no-trade observation calls for investigation. A missing file alone does not establish a market closure. Date-only calendar evidence does not establish a closing time or comparable session boundary.
- Before qualifying a source, confirm permission for the intended acquisition, retention and use, including hosted or derived display where applicable. Keep the source reference, acquisition time, checksum and revision. Review raw price jumps and bulletin flags against issuer or exchange evidence before marking a split or extending action coverage.
- Authenticated users can preview, confirm and remove a split adjustment for an owned position and a known verified action. Market-level action and coverage management remain service operations for a future privileged application interface. See [investment accounting and rollout](investment-core.md#corporate-actions-and-split-adjustments).

## Local recovery

The ignored `market-data-local/backups/` directory contains the verified `phase41_bist-pre-phase4d.dump` and its checksum and manifest. This PostgreSQL custom-format **V20** dump has 1,337,159 BIST closes for 735 listings from 30 November 2015 to 1 December 2026, 736 BIST catalog entries, and 44,085 ECB rates. It has no user accounts, trade records, or V21 corporate-action tables.

For clean local setup, prefer `phase4-bist-ecb-v21-reviewed.dump` in the same directory. It preserves the V20 market data and adds exactly the six reviewed actions and seven coverage intervals below. The accompanying manifest records their provenance and the verified restore. It contains zero user, authentication, trade, and adjustment records.

To prepare a clean local database, verify the selected dump against its checksum and manifest. Create a separate empty PostgreSQL database owned by the local application role, then restore the dump into it:

```text
pg_restore --host 127.0.0.1 --username stocks_app --dbname stocks_market_local --no-owner --no-acl --exit-on-error <dump-file>
```

Compare the restored schema and key data counts with the manifest. Point the application at the new local database and use the normal signing-key and startup setup. Flyway migrates a V20 restore to V21 and Hibernate validates it. To verify the restore without live refreshes, set `ECB_FX_SYNC_CRON=-` and `MARKET_UPDATER_MARKETS_BIST_ENABLED=false`. Run the [schema-appropriate preflight](investment-core.md#before-publishing-reporting-on-existing-data) and reconcile financial projections separately when reviewing restored user data. A schema upgrade of the V20 dump creates empty corporate-action tables.

Restore the bootstrap dump only into a separate database. A populated database needs a target-specific identity reconciliation and a reviewed import that preserves existing user-associated asset, position and trade IDs. A verified single-close correction, a missing historical slice, or a qualified new market may still require a targeted import. Use a restored copy to verify source, mapping, dry-run output and affected rows before applying it to any populated target.

The original Python and SQL tools, invocation guide and reports are in the ignored `market-data-local/archive/phase4-bootstrap/` archive. Its inventory points to the retained source files, checksums and verification evidence. The full local material includes 62 verified rename rows, 696 listing-bound rows, 736 generated listings, and 798 generated provider aliases. The tables below preserve the small reviewed reference set. Check the selected database and its manifest to confirm what it contains.

## Reviewed BIST evidence

### Rename examples

These three examples have notice-level provenance. End dates are exclusive. Consult the full reviewed local mapping for other ticker changes.

| Provider code | Asset symbol | From | Until | Source reference |
| --- | --- | --- | --- | --- |
| `MIPAZ.E` | `LYDHO` | `2015-11-30` | `2024-08-01` | `https://www.kap.org.tr/en/Bildirim/1319290` |
| `DAGHL.E` | `TRHOL` | `2015-11-30` | `2025-09-01` | `https://www.kap.org.tr/en/Bildirim/1473243` |
| `IPEKE.E` | `TRENJ` | `2015-11-30` | `2025-11-24` | `https://www.kap.org.tr/en/Bildirim/1513457` |

### Corporate actions

Verified pure bonuses use split quantity ratios. Unsupported notices remain evidence of unresolved events. An empty effective time or split term is shown as `—`.

| Market | Symbol | Trading date | Effective instant (UTC) | Kind | Old units | New units | Source reference |
| --- | --- | --- | --- | --- | --- | --- | --- |
| `BIST` | `ASELS` | `2016-05-25` | `2016-05-25T06:15:00Z` | `SPLIT` | `1` | `2` | `THB:2016-05-25:ASELS.E:03:100pct-bonus` |
| `BIST` | `ASELS` | `2020-08-05` | `2020-08-05T06:40:00Z` | `SPLIT` | `1` | `2` | `THB:2020-08-05:ASELS.E:03:100pct-bonus` |
| `BIST` | `ASELS` | `2023-08-25` | `2023-08-25T06:40:00Z` | `SPLIT` | `1` | `2` | `https://www.kap.org.tr/tr/Bildirim/1188719` |
| `BIST` | `SASA` | `2024-08-12` | `2024-08-12T06:40:00Z` | `SPLIT` | `1` | `8` | `THB:2024-08-12:SASA.E:03:700pct-bonus` |
| `BIST` | `OZBAL` | `2018-05-04` | — | `UNSUPPORTED` | — | — | `THB:2018-05-04:OZBAL.E:01-04` |
| `BIST` | `OZBAL` | `2020-02-28` | — | `UNSUPPORTED` | — | — | `THB:2020-02-28:OZBAL.E:01and04` |

### Reviewed action coverage

Coverage end dates are exclusive. The source reference records the scope of the review, including periods where the review found no quantity-changing actions.

| Market | Symbol | From | Until | Source reference |
| --- | --- | --- | --- | --- |
| `BIST` | `THYAO` | `2015-11-30` | `2026-12-02` | `THB:2015-11-30/2026-12-01:THYAO.E:cash-dividends-only` |
| `BIST` | `ASELS` | `2015-11-30` | `2026-12-02` | `https://www.kap.org.tr/tr/Bildirim/1188719` |
| `BIST` | `SASA` | `2023-05-24` | `2026-12-02` | `THB:2023-05-24/2026-12-01:SASA.E:700pct-bonus-reviewed` |
| `BIST` | `AGESA` | `2019-01-01` | `2026-12-02` | `THB:2019-01-01/2026-12-01:AVISA.E-AGESA.E:no-splits` |
| `BIST` | `MEMSA` | `2015-11-30` | `2020-11-27` | `THB:2015-11-30/2020-11-26:MEMSA.E:no-splits` |
| `BIST` | `OZBAL` | `2015-11-30` | `2022-01-13` | `THB:2015-11-30/2022-01-12:OZBAL.E:reviewed-actions-until-delisting` |
| `BIST` | `ERCB` | `2022-01-13` | `2026-12-02` | `THB:2022-01-13/2026-12-01:ERCB.E:post-merger-listing` |
