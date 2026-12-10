# Product

<!-- impeccable:product-schema 1 -->

## Platform

web

## Users

Primary users are retail equity investors—starting with the solo maintainer and Turkish/BIST investors—who execute trades in an external brokerage account, log those executions manually afterward, and review holdings and performance across multiple portfolios and currencies.

## Product Purpose

Canverse is a personal investment and trade tracker that lets investors record authoritative buy and sell executions across separate portfolios and currencies, follow open positions and weighted-average cost basis, and review realized and unrealized P&L in one place.

Success means an investor can log a trade quickly after execution, trust every displayed balance and P&L figure against their broker records, and understand both native-currency portfolio totals and reporting-currency dashboard rollups without wrestling with spreadsheets or broker clutter.

## Positioning

Canverse differentiates itself from broker apps, spreadsheets, and generic trackers through four combined commitments:

- **Strict accounting honesty:** A deterministic, replayable trade ledger with exact decimal arithmetic (`numeric(38,18)`), explicit distinction between unavailable/partial data and zero, user-confirmed corporate-action adjustments, and no fabricated cash balances or unverified return figures.
- **Multi-portfolio and multi-currency clarity:** Portfolios and realized-profit reports keep native currency groups separate without mixing totals, while custom dashboards roll up linked portfolios into a chosen reporting currency using official ECB TARGET reference rates with explicit fixing dates.
- **Built-in BIST and ECB reality:** Native support for Turkish equities (Borsa Istanbul listings, verified ticker renames, reviewed bonus-share splits), ECB FX reference rates, and bilingual English/Turkish (`en`, `tr`) usage.
- **Privacy and simplicity:** Manual trade tracking with zero broker credential linking, ads, or social clutter.

## Operating Context

- **Core ritual:** Users execute orders in their brokerage app, then manually record the buy/sell execution (asset, portfolio, quantity, price, timestamp) in Canverse and periodically review dashboards, positions, allocation, and realized earnings on desktop or mobile web (including installable PWA).
- **Reporting defaults:** Default reporting timezone is `Europe/Istanbul` (weeks start Monday) for realized-profit grouping; historical daily valuation uses exclusive end-of-UTC-day cutoffs.
- **Maintenance model:** Solo-maintained personal finance tracker with a public live deployment and demo at `https://borsa.canverse.dev`.

## Capabilities and Constraints

### Confirmed functionality

- **Dashboards:** Group owned active portfolios into custom dashboards with a configured reporting currency, showing current valuation (via ECB reference rates), unrealized and realized P&L, win rate, top positions, linked portfolios, and realized trade performance charts.
- **Portfolios:** Manage multiple active portfolios (and archive unused ones) with native per-currency totals, asset allocation, and monthly/periodic realized earnings.
- **Positions:** Track open positions with quantity, weighted-average cost basis, current market value, portfolio weight, unrealized return, and lifetime investment P&L.
- **Trades:** Record buy and sell executions using exact decimal strings (including exact Sell All quantities), backdate executions with full chronological replay, filter history by portfolio or type, and undo the latest recorded trade on a position.
- **Corporate actions and historical valuation (backend core):** Market-level corporate actions (verified splits/bonus shares and unsupported notices) never silently rewrite positions; owned positions support split-adjustment preview, explicit broker-referenced confirmation (`confirmationRef`), and removal via API. On-demand historical valuation replays trades, confirmed splits, raw daily closes, verified market sessions, and historical ECB fixings without storing user-specific daily snapshots.
- **Accounts and onboarding:** Email/password registration and sign-in plus Google OAuth, followed by a two-step onboarding flow (create first portfolio, then first dashboard).

### Durable constraints and product boundaries

- **Personal tracking tool only:** Informational tracking for the user's own records; not financial, investment, or tax advice.
- **Manual ledger scope:** No broker account/credential linking and no inferred cash balances, deposits/contributions, household budgeting, or account-level time-weighted/money-weighted returns.
- **Accounting integrity rules:** Nonzero commissions are currently rejected in the contract. Partial valuations must label priced subtotals and valued/open counts; unavailable results remain unknown (`null`) rather than `0`; full-scope returns and allocation require complete coverage. Personal session P&L stays unavailable until feeds provide verified closing cutoffs and comparable marks.
- **Authoritative record preservation:** Trade records, stable IDs, ownership boundaries, and verified market-data provenance must never be silently overwritten.
- **Planned expansion (scope open):** Expansion beyond BIST (such as US and other global equity markets) on the same multi-currency ledger model is planned; specific markets, licensed data sources, and timelines are undecided.
- **Explicitly deferred / uncommitted:** Bulk trade entry, CSV/PDF broker import, clear-all actions, dividend/cash-flow tracking, and monetization or paid tiers are deferred/uncommitted and must not be promised as existing features.
- **Legal status:** Terms of Service and Privacy Policy pages currently contain explicit placeholder drafts pending finalized legal text.

## Brand Commitments

- **Product name:** Canverse (hosted at `https://borsa.canverse.dev`; contact `candogusyilmaz@gmail.com`).
- **Languages:** English (`en`) and Turkish (`tr`), localized via Lingui and aligned to the authenticated user's locale preference.
- **Voice and posture:** Plain, factual, calm personal-tool tone—no financial-advice claims, promotional hype, ads, or social-network noise.
- **Existing brand assets:** Geometric `BrandMark` and `BrandLogo` (`web/src/shared/components/brand-logo.tsx`) and app/PWA icon set (`web/public/assets/`).

## Evidence on Hand

- **Live demo:** `https://borsa.canverse.dev` (public demo credentials documented in `README.md`).
- **Product screenshots:** `docs/screenshots/dashboard.png`, `docs/screenshots/positions.png`, `docs/screenshots/trades.png`, `docs/screenshots/portfolio-1.png`.
- **Brand and install assets:** `web/src/shared/components/brand-logo.tsx`, `web/public/assets/logo.png`, `favicon.svg`, `favicon.png`, `apple-touch-icon.png`, `pwa-192x192.png`, `pwa-512x512.png`, `pwa-maskable-512x512.png`.
- **Domain specifications:** `docs/engineering/investment-core.md`, `docs/engineering/dashboard-backend-requirements.md`, `docs/engineering/market-data.md`.
- **Absences (do not fabricate):** No customer testimonials, user-count claims, press coverage, case studies, third-party ratings, paid pricing plans, or broker-sync integrations exist.

## Product Principles

1. **Honesty over false precision:** Always distinguish unavailable or partial figures from zero, disclose FX fixing dates and coverage gaps, and withhold metrics until verified source data supports them.
2. **Authoritative ledger first:** Treat user-recorded executions and explicitly confirmed corporate actions as the single source of truth; derive positions and P&L deterministically and never silently rewrite history.
3. **Respect currency boundaries:** Keep portfolio balances and realized results grouped in native currencies rather than blending incompatible totals; convert only at explicit reporting boundaries.
4. **Quiet, private utility:** Optimize for fast post-execution trade logging and calm periodic review without requiring broker credentials, ads, or social distractions.
5. **Deep local accuracy, clean global foundation:** Handle BIST and Turkish/English retail investing accurately today while keeping asset identity, FX, and ledger semantics ready for additional markets later.

## Accessibility & Inclusion

- **Bilingual parity:** Full English (`en`) and Turkish (`tr`) localization across copy, dates, numbers, and currencies, respecting the user's selected locale.
- **Non-color financial cues:** Signed profit and loss values must always pair color with an explicit sign, label, or other visible cue.
- **Input and navigation baseline:** Full keyboard accessibility (including skip links and preserved focus in overlays), 44px minimum touch targets for primary controls on coarse pointers, and decimal-friendly numeric entry (`inputMode="decimal"`).
