# Market collector

The collector fetches a dated Borsa İstanbul (BIST) THB bulletin on demand and returns raw daily closes and availability observations for ordinary equity and ETF series. It has no scheduler or storage. Java owns the session calendar, expected listing cohort, date-effective identities, currency and unit normalization, retries, correction policy, persistence and valuation. See the [market-data runbook](../docs/engineering/market-data.md).

## Local development

From `market-collector/`, use Python 3.14 and uv. The dependency lock includes the development tools.

```sh
uv sync --locked
uv run --locked pytest
uv run --locked ruff format --check
uv run --locked ruff check
uv run --locked uvicorn app:app --host 127.0.0.1 --port 8081
```

The ordinary test suite uses synthetic ZIPs and simulated HTTP responses. With the ignored Phase 4E.1 archive present, set `MARKET_COLLECTOR_TEST_ARCHIVE=../market-data-local` and run `uv run --locked pytest -s tests/test_retained.py` to replay the comparison sessions against the retained official close bundles.

## Configuration

| Environment variable | Behavior |
| --- | --- |
| `MARKET_COLLECTOR_BIST_FIXTURES` | Optional directory of local `thbYYYYMMDD1.zip` files. Fixture mode takes precedence over live mode and never falls back to BIST. Set it to `../market-data-local/bist-raw` for a retained local example. |
| `MARKET_COLLECTOR_BIST_LIVE_ENABLED` | Only `true` enables live acquisition. Off by default. Enable after obtaining authorization for the intended automated acquisition, retention, and hosted use. |

Live mode uses the fixed HTTPS BIST host and date path with redirects and environment proxies disabled. Connection timeout is 3 seconds, read timeout is 4 seconds, and the overall HTTP deadline is 8 seconds. Limits are 2 MiB for the ZIP and 16 MiB for the CSV. Each request makes at most one acquisition attempt. The service logs the date, duration, result, observation count and checksum on success, or failure category and any upstream HTTP status on failure. [BIST data use notice](https://www.borsaistanbul.com/en/copyright-and-disclaimer-notice)

## HTTP API

```sh
curl http://127.0.0.1:8081/health
curl 'http://127.0.0.1:8081/bist/daily-prices?date=2026-12-01'
curl http://127.0.0.1:8081/openapi.json
```

`GET /health` returns `{"status":"ok"}` without contacting BIST. `GET /bist/daily-prices` requires one ISO date on or after 2015-11-30. A successful response contains `source` (`BIST_THB`), `venue` (`XIST`), `trading_date`, `mode` (`HTTP` or `RETAINED_FIXTURE`), `source_url` (the canonical bulletin URL), `sha256` (of the ZIP bytes) and a nonempty `observations` array. Live responses also include `retrieved_at` in UTC. The bulletin does not establish per-instrument timestamps or currency, so the response omits both.

Every observation preserves its full `source_code`, including the `.E` or `.F` suffix.

| Observation status | Meaning |
| --- | --- |
| `OFFICIAL_CLOSE` | Positive `CLOSING PRICE` with reported trading and no suspension flag. `raw_close` is an exact decimal string, for example `"319.25"`. |
| `SUSPENDED` | The bulletin explicitly flags a suspension. |
| `NO_TRADE` | The bulletin reports zero traded volume and no suspension. |
| `MISSING_CLOSE` | Positive traded volume and no suspension, with a zero or blank close. |

Only `OFFICIAL_CLOSE` includes a price. The previous-close and closing-auction columns are outside this contract. A structurally valid bulletin still requires reconciliation with the dated listing cohort.

Errors use a `detail` object with `code` and `message`, plus `trading_date` and `upstream_status` when available. `Retry-After` is forwarded when supplied by BIST.

| HTTP status | Codes |
| --- | --- |
| 422 | `invalid_date`, `unsupported_date` |
| 404 | `source_file_unavailable`, `fixture_unavailable` |
| 500 | `fixture_read_error` |
| 502 | `upstream_http`, `source_transport`, `invalid_zip`, `unexpected_csv_structure`, `incorrect_bulletin_date`, `conflicting_duplicate`, `invalid_numeric_value`, `partial_response`, `response_too_large` |
| 503 | `source_rate_limited`, `live_acquisition_disabled` |
| 504 | `source_timeout` |

A BIST 404 reports bulletin availability only. Use the exchange calendar to establish whether the session was open.

## Docker

From `market-collector/`, build the image and mount the ignored, local fixture directory read-only for a development run.

```sh
docker build -t stocks-market-collector .
docker run --rm -p 127.0.0.1:8081:8081 \
  --mount "type=bind,source=ABSOLUTE_THB_FIXTURE_DIRECTORY,target=/fixtures,readonly" \
  -e MARKET_COLLECTOR_BIST_FIXTURES=/fixtures stocks-market-collector
```

Replace `ABSOLUTE_THB_FIXTURE_DIRECTORY` with the absolute path to `market-data-local/bist-raw` or a directory holding synthetic fixture ZIPs. The image uses a non-root user, one Uvicorn worker, and a process health check. For Dokploy, use `market-collector/` as the build context and have Java reach the service on the private network at port `8081`. Public ingress and port publishing are unnecessary for that setup.

