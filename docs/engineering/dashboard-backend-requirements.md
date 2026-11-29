# Investment reporting

Position valuation, portfolio summaries and dashboards use the same backend arithmetic. Market value uses quantity times the latest eligible price in the position currency. Unrealized P&L subtracts remaining weighted-average basis, and unrealized return divides by positive basis. Lifetime investment P&L adds lifetime realized sale profit to current unrealized profit. Portfolio and historical profit reports stay in native currency groups. Trade amounts describe executions outside the application. There is no cash balance, contribution, or account return inferred from them.

A dashboard includes all linked, owned, active portfolios, including empty members. Its current valuation uses the configured reporting currency. Current FX uses positive, matching USD-base observations no more than 96 hours old. The provider reports the observation time in UTC, the app polls daily, and the cutoff accommodates ordinary weekends. Seed, missing and incompatible observations reduce coverage. Converted dashboard cost and unrealized P&L are latest-FX restatements. Historical reporting-currency profit needs Phase 4.

An open position can use a dated last observation up to seven days old for valuation. Partial valuation shows the priced subtotal and valued/open counts. Unknown monetary results are null. Empty open exposure is zero, and allocation and full-scope returns require complete coverage. Realized sums and charts use effective execution time and sale coverage. The reporting timezone is set by `REPORTING_TIMEZONE` and defaults to `Europe/Istanbul`. Weeks start Monday. Unknown sale projections leave their bucket and the affected cumulative total unavailable.

## Personal session P&L

For a verified market interval, use `ending value âˆ’ opening value âˆ’ gross buys + gross sales`. Executions at the opening cutoff contribute to opening exposure. Later executions through the ending cutoff contribute to gross flows. Include intraday closures, and require a mark at a boundary only when exposure there is positive. A position with remaining exposure requires an ending mark at or after its last included execution. Backdated writes and undo change the next report through the existing trade facts and replay.

Capital-committed return is session P&L divided by opening value plus gross buys. Use a positive denominator. Aggregate comparable complete groups by summing profit and committed capital before division. Gross buys can count the same capital again after a sale and reinvestment.

Both BIST feeds currently lack the verified prior closing cutoff and comparable mark provenance needed for publication. TradingView's unauthenticated scanner sample marked its data as 900 seconds delayed and returned different minute and daily bar times. Sabah's response provided a dated feed header and per-row clock times, so ingestion uses the header date. It did not establish an independent previous close or instrument-level closing cutoff. The application keeps session P&L unavailable while those inputs are unverified. Historical asset marks, FX, and broader market session support remain Phase 4 work.

## API

`/api/positions` returns open rows and native valuations. `/api/portfolios/{id}` and `/api/dashboards/{id}` return backend valuation and profit groups. The `/realized-profit` reads return native period and cumulative series. Trade input quantity and price and the available quantity used for execution are decimal strings, with up to 20 whole digits and 18 fractional digits. Financial display results remain JSON numbers. See the [database rollout guide](investment-core.md) before publishing reports on existing data.
