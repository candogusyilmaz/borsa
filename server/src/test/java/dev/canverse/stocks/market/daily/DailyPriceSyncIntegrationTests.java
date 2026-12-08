package dev.canverse.stocks.market.daily;

import static dev.canverse.stocks.investment.trade.Trade.Type.BUY;
import static org.assertj.core.api.Assertions.assertThat;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import dev.canverse.stocks.account.user.User;
import dev.canverse.stocks.investment.action.CorporateActionService;
import dev.canverse.stocks.investment.trade.CreateTradeRequest;
import dev.canverse.stocks.investment.trade.TradeService;
import dev.canverse.stocks.investment.valuation.HistoricalValuationService;
import dev.canverse.stocks.market.daily.DailyPriceSyncService.Outcome;
import java.io.IOException;
import java.math.BigDecimal;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.sql.Date;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.transaction.support.TransactionTemplate;

@SpringBootTest
class DailyPriceSyncIntegrationTests {

    private static final String TEST_MARKET = "TESTMKT";
    private static final String TEST_MIC = "XTST";
    private static final String TEST_PROVIDER = "TEST_DAILY";
    private static final String SHA_1 = "1".repeat(64);
    private static final String SHA_2 = "2".repeat(64);

    private static HttpServer server;
    private static final AtomicReference<StubHandler> handler = new AtomicReference<>();

    @Autowired
    private DailyPriceSyncService syncService;
    @Autowired
    private JdbcTemplate jdbc;
    @Autowired
    private TransactionTemplate transaction;
    @Autowired
    private TradeService trades;
    @Autowired
    private CorporateActionService actions;
    @Autowired
    private HistoricalValuationService valuation;

    private final List<Long> userIds = new ArrayList<>();
    private final List<Long> portfolioIds = new ArrayList<>();
    private long marketId;
    private long calendarBatchId;
    private long assetA;
    private long assetB;
    private long assetGbx;

    @FunctionalInterface
    interface StubHandler {
        StubResponse handle(String path, String query);
    }

    record StubResponse(int status, String body) {}

    @BeforeAll
    static void startCollectorStub() throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", DailyPriceSyncIntegrationTests::dispatch);
        server.start();
    }

    @AfterAll
    static void stopCollectorStub() {
        if (server != null) {
            server.stop(0);
        }
    }

    private static void dispatch(HttpExchange exchange) throws IOException {
        var current = handler.get();
        var stub = current == null
            ? new StubResponse(500, "{\"detail\":{\"code\":\"fixture_read_error\",\"message\":\"No stub handler\"}}")
            : current.handle(exchange.getRequestURI().getPath(), exchange.getRequestURI().getQuery());
        var bytes = stub.body().getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().add("Content-Type", "application/json");
        exchange.sendResponseHeaders(stub.status(), bytes.length);
        exchange.getResponseBody().write(bytes);
        exchange.close();
    }

    @DynamicPropertySource
    static void registerCollectorProperties(DynamicPropertyRegistry registry) {
        registry.add("app.market-data.daily-sync.enabled", () -> "false");
        registry.add("app.market-data.daily-sync.collector-base-url", () -> "http://127.0.0.1:" + server.getAddress().getPort());
        registry.add("app.market-data.daily-sync.allow-fixtures", () -> "true");
        registry.add("app.market-data.daily-sync.markets.testmkt.enabled", () -> "false");
        registry.add("app.market-data.daily-sync.markets.testmkt.available-after", () -> "18:30");
        registry.add("app.market-data.daily-sync.markets.testmkt.provider", () -> TEST_PROVIDER);
        registry.add("app.market-data.daily-sync.markets.testmkt.collector-path", () -> "testmkt");
        registry.add("app.market-data.daily-sync.markets.testmkt.asset-types", () -> "STOCK,ETF");
        registry.add("app.market-data.daily-sync.markets.testmkt.start-date", () -> "2026-11-20");
        registry.add("app.market-data.daily-sync.markets.testmkt.max-sessions-per-run", () -> "5");
    }

    @BeforeEach
    void setUp() {
        handler.set(null);
        cleanupTestMarket();
        transaction.executeWithoutResult(status -> {
            marketId = jdbc.queryForObject("""
                INSERT INTO market.markets (name, code, mic, type, timezone, is_active, created_at, updated_at)
                VALUES ('Test Exchange', ?, ?, 'STOCK_EXCHANGE', 'Europe/Istanbul', true, now(), now())
                RETURNING id
                """, Long.class, TEST_MARKET, TEST_MIC);

            calendarBatchId = jdbc.queryForObject("""
                INSERT INTO market.data_import_batches
                    (dataset, source, source_scope, source_ref, source_sha256, retrieved_at, first_date, last_date, mapping_revision)
                VALUES ('MARKET_SESSIONS', 'TEST_CALENDAR', ?, 'test-calendar', ?, now(), '2026-11-20', '2026-12-10', 'test-cal-v1')
                RETURNING id
                """, Long.class, TEST_MARKET, SHA_1);

            assetA = createAsset("ALPHA", "STOCK", "TRY", LocalDate.of(2020, 1, 1), null, true);
            assetB = createAsset("BETA", "ETF", "TRY", LocalDate.of(2020, 1, 1), null, true);
            assetGbx = createAsset("GAMMA", "STOCK", "GBP", LocalDate.of(2020, 1, 1), null, true);

            // Date-effective rename on ALPHA: OLDALPHA.E -> ALPHA.E effective 2026-11-24
            createAlias("OLDALPHA.E", assetA, "TRY", "TRY", BigDecimal.ONE, LocalDate.of(2020, 1, 1), LocalDate.of(2026, 11, 24));
            createAlias("ALPHA.E", assetA, "TRY", "TRY", BigDecimal.ONE, LocalDate.of(2026, 11, 24), null);
            createAlias("BETA.F", assetB, "TRY", "TRY", BigDecimal.ONE, LocalDate.of(2020, 1, 1), null);
            createAlias("GAMMA.E", assetGbx, "GBP", "GBX", new BigDecimal("0.01"), LocalDate.of(2020, 1, 1), null);
        });
    }

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
        cleanupTestMarket();
    }

    @Test
    void acceptsDailyPricesPreservesPrecisionHandlesRepeatsAndRejectsConflictsWithoutOverwriting() {
        var day = LocalDate.of(2026, 12, 1);
        var now = Instant.parse("2026-12-01T16:00:00Z"); // 19:00 Istanbul
        insertSession(day, true, null, null);
        insertQuote(assetA, "TRY", new BigDecimal("999.00"));

        handler.set((path, query) -> {
            assertThat(path).isEqualTo("/testmkt/daily-prices");
            assertThat(query).isEqualTo("date=2026-12-01");
            return new StubResponse(200, jsonResponse(day, SHA_1, """
                {"source_code":"ALPHA.E","status":"OFFICIAL_CLOSE","raw_close":"319.250000000000000001"},
                {"source_code":"BETA.F","status":"NO_TRADE"},
                {"source_code":"GAMMA.E","status":"OFFICIAL_CLOSE","raw_close":"1234.50"}
                """));
        });

        var first = syncService.syncSession(TEST_MARKET, day, now);
        assertThat(first.outcome()).isEqualTo(Outcome.ACCEPTED);
        assertThat(first.batchId()).isNotNull();
        assertThat(first.pricedCount()).isEqualTo(2);
        assertThat(first.suspendedCount()).isZero();
        assertThat(first.noTradeCount()).isEqualTo(1);

        assertThat(storedPrice(assetA, day)).isEqualByComparingTo("319.250000000000000001");
        assertThat(storedPrice(assetA, day).toPlainString()).isEqualTo("319.250000000000000001");
        assertThat(storedPrice(assetGbx, day)).isEqualByComparingTo("12.345");
        assertThat(storedPrice(assetB, day)).isNull();
        assertThat(dailyBatchCount()).isEqualTo(1);
        // Current quotes remain strictly untouched by daily close sync.
        assertThat(jdbc.queryForObject("SELECT last FROM market.asset_quotes WHERE asset_id = ?", BigDecimal.class, assetA))
            .isEqualByComparingTo("999.00");

        // Repeated identical import is idempotent and writes no new batch.
        var repeat = syncService.syncSession(TEST_MARKET, day, now);
        assertThat(repeat.outcome()).isEqualTo(Outcome.UNCHANGED);
        assertThat(dailyBatchCount()).isEqualTo(1);

        // Conflicting close price does NOT overwrite stored history.
        handler.set((path, query) -> new StubResponse(200, jsonResponse(day, SHA_2, """
            {"source_code":"ALPHA.E","status":"OFFICIAL_CLOSE","raw_close":"319.26"},
            {"source_code":"BETA.F","status":"NO_TRADE"},
            {"source_code":"GAMMA.E","status":"OFFICIAL_CLOSE","raw_close":"1234.50"}
            """)));
        var priceConflict = syncService.syncSession(TEST_MARKET, day, now);
        assertThat(priceConflict.outcome()).isEqualTo(Outcome.CONFLICT);
        assertThat(storedPrice(assetA, day)).isEqualByComparingTo("319.250000000000000001");
        assertThat(dailyBatchCount()).isEqualTo(1);

        // Previously NO_TRADE asset becoming priced also conflicts and is not silently merged.
        handler.set((path, query) -> new StubResponse(200, jsonResponse(day, SHA_2, """
            {"source_code":"ALPHA.E","status":"OFFICIAL_CLOSE","raw_close":"319.250000000000000001"},
            {"source_code":"BETA.F","status":"OFFICIAL_CLOSE","raw_close":"45.00"},
            {"source_code":"GAMMA.E","status":"OFFICIAL_CLOSE","raw_close":"1234.50"}
            """)));
        var addedPriceConflict = syncService.syncSession(TEST_MARKET, day, now);
        assertThat(addedPriceConflict.outcome()).isEqualTo(Outcome.CONFLICT);
        assertThat(storedPrice(assetB, day)).isNull();
        assertThat(dailyBatchCount()).isEqualTo(1);
    }

    @Test
    void resolvesDateEffectiveRenameToSameAssetIdentity() {
        var beforeRename = LocalDate.of(2026, 11, 23);
        var afterRename = LocalDate.of(2026, 11, 24);
        var now = Instant.parse("2026-11-25T16:00:00Z");
        insertSession(beforeRename, true, null, null);
        insertSession(afterRename, true, null, null);

        handler.set((path, query) -> {
            if ("date=2026-11-23".equals(query)) {
                return new StubResponse(200, jsonResponse(beforeRename, SHA_1, """
                    {"source_code":"OLDALPHA.E","status":"OFFICIAL_CLOSE","raw_close":"81.65"},
                    {"source_code":"BETA.F","status":"SUSPENDED"},
                    {"source_code":"GAMMA.E","status":"OFFICIAL_CLOSE","raw_close":"500.00"}
                    """));
            }
            return new StubResponse(200, jsonResponse(afterRename, SHA_2, """
                {"source_code":"ALPHA.E","status":"OFFICIAL_CLOSE","raw_close":"75.45"},
                {"source_code":"BETA.F","status":"SUSPENDED"},
                {"source_code":"GAMMA.E","status":"OFFICIAL_CLOSE","raw_close":"510.00"}
                """));
        });

        var results = syncService.syncDueSessions(TEST_MARKET, now);
        assertThat(results).extracting(DailyPriceSyncService.SessionSyncResult::outcome)
            .containsExactly(Outcome.ACCEPTED, Outcome.ACCEPTED);
        assertThat(storedPrice(assetA, beforeRename)).isEqualByComparingTo("81.65");
        assertThat(storedPrice(assetA, afterRename)).isEqualByComparingTo("75.45");
    }

    @Test
    void rejectsIncompleteUnmappedAndMissingCloseObservationsAtomically() {
        var day = LocalDate.of(2026, 12, 2);
        var now = Instant.parse("2026-12-02T16:00:00Z");
        insertSession(day, true, null, null);

        // Missing expected listing GAMMA.E
        handler.set((path, query) -> new StubResponse(200, jsonResponse(day, SHA_1, """
            {"source_code":"ALPHA.E","status":"OFFICIAL_CLOSE","raw_close":"10.00"},
            {"source_code":"BETA.F","status":"OFFICIAL_CLOSE","raw_close":"20.00"}
            """)));
        assertThat(syncService.syncSession(TEST_MARKET, day, now).outcome()).isEqualTo(Outcome.REJECTED);
        assertThat(dailyBatchCount()).isZero();

        // Unknown / unmapped listing NEWIPO.E
        handler.set((path, query) -> new StubResponse(200, jsonResponse(day, SHA_1, """
            {"source_code":"ALPHA.E","status":"OFFICIAL_CLOSE","raw_close":"10.00"},
            {"source_code":"BETA.F","status":"OFFICIAL_CLOSE","raw_close":"20.00"},
            {"source_code":"GAMMA.E","status":"OFFICIAL_CLOSE","raw_close":"300.00"},
            {"source_code":"NEWIPO.E","status":"OFFICIAL_CLOSE","raw_close":"40.00"}
            """)));
        assertThat(syncService.syncSession(TEST_MARKET, day, now).outcome()).isEqualTo(Outcome.REJECTED);
        assertThat(dailyBatchCount()).isZero();

        // MISSING_CLOSE observation (traded volume > 0 but blank/zero close)
        handler.set((path, query) -> new StubResponse(200, jsonResponse(day, SHA_1, """
            {"source_code":"ALPHA.E","status":"OFFICIAL_CLOSE","raw_close":"10.00"},
            {"source_code":"BETA.F","status":"MISSING_CLOSE"},
            {"source_code":"GAMMA.E","status":"OFFICIAL_CLOSE","raw_close":"300.00"}
            """)));
        assertThat(syncService.syncSession(TEST_MARKET, day, now).outcome()).isEqualTo(Outcome.REJECTED);
        assertThat(dailyBatchCount()).isZero();

        // Reviewed active asset without a valid provider alias fails incomplete_catalog
        transaction.executeWithoutResult(status -> createAsset("UNALIASED", "STOCK", "TRY", LocalDate.of(2026, 1, 1), null, true));
        handler.set((path, query) -> new StubResponse(200, jsonResponse(day, SHA_1, """
            {"source_code":"ALPHA.E","status":"OFFICIAL_CLOSE","raw_close":"10.00"},
            {"source_code":"BETA.F","status":"OFFICIAL_CLOSE","raw_close":"20.00"},
            {"source_code":"GAMMA.E","status":"OFFICIAL_CLOSE","raw_close":"300.00"}
            """)));
        var catalogReject = syncService.syncSession(TEST_MARKET, day, now);
        assertThat(catalogReject.outcome()).isEqualTo(Outcome.REJECTED);
        assertThat(catalogReject.reason()).isEqualTo("incomplete_catalog");
        assertThat(dailyBatchCount()).isZero();
    }

    @Test
    void handlesAllUnpricedSessionAndPreventsRedundantRefetchOrSilentOverwrite() {
        var day = LocalDate.of(2026, 12, 8);
        var now = Instant.parse("2026-12-08T16:00:00Z");
        insertSession(day, true, null, null);

        var calls = new AtomicInteger();
        handler.set((path, query) -> {
            calls.incrementAndGet();
            return new StubResponse(200, jsonResponse(day, SHA_1, """
                {"source_code":"ALPHA.E","status":"NO_TRADE"},
                {"source_code":"BETA.F","status":"SUSPENDED"},
                {"source_code":"GAMMA.E","status":"NO_TRADE"}
                """));
        });

        var accepted = syncService.syncDueSessions(TEST_MARKET, now);
        assertThat(accepted).hasSize(1);
        assertThat(accepted.getFirst().outcome()).isEqualTo(Outcome.ACCEPTED);
        assertThat(accepted.getFirst().pricedCount()).isZero();
        assertThat(accepted.getFirst().noTradeCount()).isEqualTo(2);
        assertThat(accepted.getFirst().suspendedCount()).isEqualTo(1);
        assertThat(dailyBatchCount()).isEqualTo(1);

        // Next due-session scan recognizes the zero-close accepted batch and makes zero collector calls.
        assertThat(syncService.syncDueSessions(TEST_MARKET, now)).isEmpty();
        assertThat(calls.get()).isEqualTo(1);

        // Repeating the same zero-close response is unchanged.
        assertThat(syncService.syncSession(TEST_MARKET, day, now).outcome()).isEqualTo(Outcome.UNCHANGED);

        // A later response introducing prices on the already-accepted zero-close day is flagged as CONFLICT.
        handler.set((path, query) -> new StubResponse(200, jsonResponse(day, SHA_2, """
            {"source_code":"ALPHA.E","status":"OFFICIAL_CLOSE","raw_close":"10.00"},
            {"source_code":"BETA.F","status":"SUSPENDED"},
            {"source_code":"GAMMA.E","status":"NO_TRADE"}
            """)));
        assertThat(syncService.syncSession(TEST_MARKET, day, now).outcome()).isEqualTo(Outcome.CONFLICT);
        assertThat(storedPrice(assetA, day)).isNull();
    }

    @Test
    void recoversMissedSessionsAcrossScheduledRunsWithoutBlockingLaterSessionsAndFeedsHistoricalValuation() {
        var day1 = LocalDate.of(2026, 12, 2);
        var day2 = LocalDate.of(2026, 12, 3);
        var closedDay = LocalDate.of(2026, 12, 4);
        var halfDay = LocalDate.of(2026, 12, 5); // explicit closes_at 09:40Z (12:40 Istanbul)
        var pendingDay = LocalDate.of(2026, 12, 6); // future relative to now

        insertSession(day1, true, null, null);
        insertSession(day2, true, null, null);
        insertSession(closedDay, false, null, null);
        insertSession(halfDay, true, Instant.parse("2026-12-05T06:40:00Z"), Instant.parse("2026-12-05T09:40:00Z"));
        insertSession(pendingDay, true, null, null);

        var now = Instant.parse("2026-12-05T10:00:00Z"); // 13:00 Istanbul on halfDay
        var day1Calls = new AtomicInteger();
        var day2Available = new AtomicInteger();

        handler.set((path, query) -> {
            if ("date=2026-12-02".equals(query)) {
                if (day1Calls.incrementAndGet() == 1) {
                    return new StubResponse(504, "{\"detail\":{\"code\":\"source_timeout\",\"message\":\"Timeout\"}}");
                }
                return new StubResponse(200, jsonResponse(day1, SHA_1, """
                    {"source_code":"ALPHA.E","status":"OFFICIAL_CLOSE","raw_close":"100.00"},
                    {"source_code":"BETA.F","status":"OFFICIAL_CLOSE","raw_close":"50.00"},
                    {"source_code":"GAMMA.E","status":"OFFICIAL_CLOSE","raw_close":"200.00"}
                    """));
            }
            if ("date=2026-12-03".equals(query)) {
                if (day2Available.get() == 0) {
                    return new StubResponse(404, "{\"detail\":{\"code\":\"source_file_unavailable\",\"message\":\"Not published\"}}");
                }
                return new StubResponse(200, jsonResponse(day2, SHA_1, """
                    {"source_code":"ALPHA.E","status":"OFFICIAL_CLOSE","raw_close":"110.00"},
                    {"source_code":"BETA.F","status":"OFFICIAL_CLOSE","raw_close":"55.00"},
                    {"source_code":"GAMMA.E","status":"OFFICIAL_CLOSE","raw_close":"210.00"}
                    """));
            }
            if ("date=2026-12-05".equals(query)) {
                return new StubResponse(200, jsonResponse(halfDay, SHA_1, """
                    {"source_code":"ALPHA.E","status":"OFFICIAL_CLOSE","raw_close":"120.00"},
                    {"source_code":"BETA.F","status":"OFFICIAL_CLOSE","raw_close":"60.00"},
                    {"source_code":"GAMMA.E","status":"OFFICIAL_CLOSE","raw_close":"220.00"}
                    """));
            }
            return new StubResponse(404, "{\"detail\":{\"code\":\"fixture_unavailable\",\"message\":\"Unexpected date\"}}");
        });

        // First run: halfDay succeeds first (newest-first), day2 is 404 and day1 times out without immediate retry; closed & pending skipped.
        var firstRun = syncService.syncDueSessions(TEST_MARKET, now);
        assertThat(firstRun).extracting(DailyPriceSyncService.SessionSyncResult::tradingDate).containsExactly(halfDay, day2, day1);
        assertThat(firstRun).extracting(DailyPriceSyncService.SessionSyncResult::outcome)
            .containsExactly(Outcome.ACCEPTED, Outcome.ACQUISITION_FAILED, Outcome.ACQUISITION_FAILED);
        assertThat(day1Calls.get()).isEqualTo(1);

        // Second scheduled run: day2 is still 404 and day1 recovers; already-accepted halfDay is not requested again.
        var secondRun = syncService.syncDueSessions(TEST_MARKET, now);
        assertThat(secondRun).extracting(DailyPriceSyncService.SessionSyncResult::tradingDate).containsExactly(day2, day1);
        assertThat(secondRun).extracting(DailyPriceSyncService.SessionSyncResult::outcome)
            .containsExactly(Outcome.ACQUISITION_FAILED, Outcome.ACCEPTED);

        // Third scheduled run: day2 is now available and recovered cleanly.
        day2Available.set(1);
        var thirdRun = syncService.syncDueSessions(TEST_MARKET, now);
        assertThat(thirdRun).extracting(DailyPriceSyncService.SessionSyncResult::tradingDate).containsExactly(day2);
        assertThat(thirdRun).extracting(DailyPriceSyncService.SessionSyncResult::outcome).containsExactly(Outcome.ACCEPTED);

        // Fourth run: completely caught up, zero collector calls.
        assertThat(syncService.syncDueSessions(TEST_MARKET, now)).isEmpty();

        // Verify newly synced closes work seamlessly with existing HistoricalValuationService.
        long owner = createUser();
        long portfolioId = createPortfolio(owner);
        authenticate(owner);
        actions.recordCoverage(TEST_MARKET, "ALPHA", LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 10), "test-coverage");
        trades.recordTrade(portfolioId, new CreateTradeRequest(BUY, Long.toString(assetA), "TRY", "10", "100", BigDecimal.ZERO,
            Instant.parse("2026-12-02T08:00:00Z"), null, List.of()));

        var series = valuation.evaluate(owner, List.of(portfolioId), day1, halfDay, "TRY");
        assertThat(series.points()).hasSize(4);
        assertThat(series.points().get(0).marketValue()).isEqualByComparingTo("1000"); // Dec 2: 10 * 100
        assertThat(series.points().get(1).marketValue()).isEqualByComparingTo("1100"); // Dec 3: 10 * 110
        assertThat(series.points().get(2).marketValue()).isEqualByComparingTo("1100"); // Dec 4 closed: carried Dec 3
        assertThat(series.points().get(3).marketValue()).isEqualByComparingTo("1200"); // Dec 5 half-day: 10 * 120
    }

    @Test
    void rateLimitStopsRemainingSessionsInCurrentRunAndNextRunRecoversAll() {
        var day1 = LocalDate.of(2026, 12, 2);
        var day2 = LocalDate.of(2026, 12, 3);
        var now = Instant.parse("2026-12-03T16:00:00Z");
        insertSession(day1, true, null, null);
        insertSession(day2, true, null, null);

        var calls = new AtomicInteger();
        handler.set((path, query) -> {
            calls.incrementAndGet();
            return new StubResponse(503, "{\"detail\":{\"code\":\"source_rate_limited\",\"message\":\"Rate limited\"}}");
        });

        // Rate limit stops the run after day2 without requesting day1.
        var limitedRun = syncService.syncDueSessions(TEST_MARKET, now);
        assertThat(limitedRun).hasSize(1);
        assertThat(limitedRun.getFirst().tradingDate()).isEqualTo(day2);
        assertThat(limitedRun.getFirst().outcome()).isEqualTo(Outcome.ACQUISITION_FAILED);
        assertThat(limitedRun.getFirst().reason()).isEqualTo("source_rate_limited");
        assertThat(limitedRun.getFirst().stopRun()).isTrue();
        assertThat(calls.get()).isEqualTo(1);

        // Next scheduled run recovers both unresolved sessions cleanly.
        handler.set((path, query) -> {
            var requestedDate = "date=2026-12-02".equals(query) ? day1 : day2;
            return new StubResponse(200, jsonResponse(requestedDate, SHA_1, """
                {"source_code":"ALPHA.E","status":"OFFICIAL_CLOSE","raw_close":"100.00"},
                {"source_code":"BETA.F","status":"OFFICIAL_CLOSE","raw_close":"50.00"},
                {"source_code":"GAMMA.E","status":"OFFICIAL_CLOSE","raw_close":"200.00"}
                """));
        });
        var recoveredRun = syncService.syncDueSessions(TEST_MARKET, now);
        assertThat(recoveredRun).extracting(DailyPriceSyncService.SessionSyncResult::tradingDate).containsExactly(day2, day1);
        assertThat(recoveredRun).extracting(DailyPriceSyncService.SessionSyncResult::outcome)
            .containsExactly(Outcome.ACCEPTED, Outcome.ACCEPTED);
    }

    @Test
    void backfillsMissingPricesAfterPartialHistoricalImportAndCorrectionBatchWithoutOverwritingExisting() {
        var partialDay = LocalDate.of(2026, 12, 1);
        var conflictPartialDay = LocalDate.of(2026, 12, 2);
        var correctionOnlyDay = LocalDate.of(2026, 12, 3);
        var now = Instant.parse("2026-12-03T16:00:00Z");

        insertSession(partialDay, true, null, null);
        insertSession(conflictPartialDay, true, null, null);
        insertSession(correctionOnlyDay, true, null, null);

        // Seed a partial multi-day historical import (only ALPHA on Dec 1 & Dec 2) and a single-day correction batch (only ALPHA on Dec 3).
        long partialBatchId = transaction.execute(status -> jdbc.queryForObject("""
            INSERT INTO market.data_import_batches
                (dataset, source, source_scope, source_ref, source_sha256, retrieved_at, first_date, last_date, mapping_revision)
            VALUES ('DAILY_CLOSE', 'MANUAL_BACKFILL', ?, 'partial-slice', ?, now(), '2026-12-01', '2026-12-02', 'partial-v1')
            RETURNING id
            """, Long.class, TEST_MIC, SHA_1));
        long correctionBatchId = transaction.execute(status -> jdbc.queryForObject("""
            INSERT INTO market.data_import_batches
                (dataset, source, source_scope, source_ref, source_sha256, retrieved_at, first_date, last_date, mapping_revision,
                 correction_ref, correction_evidence)
            VALUES ('DAILY_CLOSE', ?, ?, 'correction-slice', ?, now(), '2026-12-03', '2026-12-03', 'correction-v1',
                    'REVIEW-2026-12-03', '[{"symbol":"ALPHA"}]'::jsonb)
            RETURNING id
            """, Long.class, TEST_PROVIDER, TEST_MIC, SHA_1));

        insertStoredPrice(assetA, partialDay, "TRY", new BigDecimal("100.00"), partialBatchId);
        insertStoredPrice(assetA, conflictPartialDay, "TRY", new BigDecimal("99.00"), partialBatchId);
        insertStoredPrice(assetA, correctionOnlyDay, "TRY", new BigDecimal("105.00"), correctionBatchId);

        handler.set((path, query) -> {
            if ("date=2026-12-01".equals(query)) {
                return new StubResponse(200, jsonResponse(partialDay, SHA_2, """
                    {"source_code":"ALPHA.E","status":"OFFICIAL_CLOSE","raw_close":"100.00"},
                    {"source_code":"BETA.F","status":"NO_TRADE"},
                    {"source_code":"GAMMA.E","status":"OFFICIAL_CLOSE","raw_close":"1234.50"}
                    """));
            }
            if ("date=2026-12-02".equals(query)) {
                return new StubResponse(200, jsonResponse(conflictPartialDay, SHA_2, """
                    {"source_code":"ALPHA.E","status":"OFFICIAL_CLOSE","raw_close":"100.00"},
                    {"source_code":"BETA.F","status":"NO_TRADE"},
                    {"source_code":"GAMMA.E","status":"OFFICIAL_CLOSE","raw_close":"1300.00"}
                    """));
            }
            return new StubResponse(200, jsonResponse(correctionOnlyDay, SHA_2, """
                {"source_code":"ALPHA.E","status":"OFFICIAL_CLOSE","raw_close":"105.00"},
                {"source_code":"BETA.F","status":"SUSPENDED"},
                {"source_code":"GAMMA.E","status":"OFFICIAL_CLOSE","raw_close":"1500.00"}
                """));
        });

        // All three sessions are discovered because neither partial prices nor a correction batch mark a session complete.
        var run = syncService.syncDueSessions(TEST_MARKET, now);
        assertThat(run).extracting(DailyPriceSyncService.SessionSyncResult::tradingDate)
            .containsExactly(correctionOnlyDay, conflictPartialDay, partialDay);
        assertThat(run).extracting(DailyPriceSyncService.SessionSyncResult::outcome)
            .containsExactly(Outcome.ACCEPTED, Outcome.CONFLICT, Outcome.ACCEPTED);
        assertThat(run.get(0).pricedCount()).isEqualTo(1);
        assertThat(run.get(2).pricedCount()).isEqualTo(1);

        // Dec 1 & Dec 3 missing GAMMA prices were backfilled while existing ALPHA prices and their original batch IDs stayed untouched.
        assertThat(storedPrice(assetA, partialDay)).isEqualByComparingTo("100.00");
        assertThat(storedBatchId(assetA, partialDay)).isEqualTo(partialBatchId);
        assertThat(storedPrice(assetGbx, partialDay)).isEqualByComparingTo("12.345");

        assertThat(storedPrice(assetA, correctionOnlyDay)).isEqualByComparingTo("105.00");
        assertThat(storedBatchId(assetA, correctionOnlyDay)).isEqualTo(correctionBatchId);
        assertThat(storedPrice(assetGbx, correctionOnlyDay)).isEqualByComparingTo("15");

        // Dec 2 conflicted on ALPHA (99.00 vs 100.00): neither overwrote ALPHA nor partially inserted GAMMA.
        assertThat(storedPrice(assetA, conflictPartialDay)).isEqualByComparingTo("99.00");
        assertThat(storedBatchId(assetA, conflictPartialDay)).isEqualTo(partialBatchId);
        assertThat(storedPrice(assetGbx, conflictPartialDay)).isNull();

        // Next run only sees the still-unresolved Dec 2 conflict; completed Dec 1 & Dec 3 are skipped.
        var nextRun = syncService.syncDueSessions(TEST_MARKET, now);
        assertThat(nextRun).extracting(DailyPriceSyncService.SessionSyncResult::tradingDate).containsExactly(conflictPartialDay);
        assertThat(nextRun).extracting(DailyPriceSyncService.SessionSyncResult::outcome).containsExactly(Outcome.CONFLICT);
    }

    @Test
    void repeatedEarlierFailuresBeyondSessionLimitDoNotStarveLaterSessions() {
        // Test market max-sessions-per-run is 5. Create 5 permanently failing earlier sessions plus 2 healthy later sessions.
        var failingDays = List.of(LocalDate.of(2026, 11, 23), LocalDate.of(2026, 11, 24), LocalDate.of(2026, 11, 25),
            LocalDate.of(2026, 11, 26), LocalDate.of(2026, 11, 27));
        var healthyDay6 = LocalDate.of(2026, 11, 30);
        var healthyDay7 = LocalDate.of(2026, 12, 1);
        var healthyDay8 = LocalDate.of(2026, 12, 2);

        failingDays.forEach(d -> insertSession(d, true, null, null));
        insertSession(healthyDay6, true, null, null);
        insertSession(healthyDay7, true, null, null);
        insertSession(healthyDay8, true, null, null);

        handler.set((path, query) -> {
            var requested = LocalDate.parse(query.substring("date=".length()));
            if (failingDays.contains(requested)) {
                return new StubResponse(404, "{\"detail\":{\"code\":\"source_file_unavailable\",\"message\":\"Unavailable\"}}");
            }
            return new StubResponse(200, jsonResponse(requested, SHA_1, """
                {"source_code":"ALPHA.E","status":"OFFICIAL_CLOSE","raw_close":"100.00"},
                {"source_code":"BETA.F","status":"NO_TRADE"},
                {"source_code":"GAMMA.E","status":"OFFICIAL_CLOSE","raw_close":"200.00"}
                """));
        });

        // At Dec 1 evening: 7 sessions are due (exceeding limit=5), yet healthy Day 7 and Day 6 are synced immediately.
        var run1 = syncService.syncDueSessions(TEST_MARKET, Instant.parse("2026-12-01T16:00:00Z"));
        assertThat(run1).hasSize(5);
        assertThat(run1.subList(0, 2)).extracting(DailyPriceSyncService.SessionSyncResult::tradingDate)
            .containsExactly(healthyDay7, healthyDay6);
        assertThat(run1.subList(0, 2)).extracting(DailyPriceSyncService.SessionSyncResult::outcome)
            .containsExactly(Outcome.ACCEPTED, Outcome.ACCEPTED);
        assertThat(storedPrice(assetA, healthyDay6)).isEqualByComparingTo("100.00");
        assertThat(storedPrice(assetA, healthyDay7)).isEqualByComparingTo("100.00");

        // Next day (Dec 2 evening): all 5 earlier sessions still fail, yet new healthy Day 8 is still synced without starvation.
        var run2 = syncService.syncDueSessions(TEST_MARKET, Instant.parse("2026-12-02T16:00:00Z"));
        assertThat(run2).hasSize(5);
        assertThat(run2.getFirst().tradingDate()).isEqualTo(healthyDay8);
        assertThat(run2.getFirst().outcome()).isEqualTo(Outcome.ACCEPTED);
        assertThat(storedPrice(assetA, healthyDay8)).isEqualByComparingTo("100.00");
    }

    private long createAsset(String symbol, String type, String currency, LocalDate listedFrom, LocalDate listedUntil, boolean active) {
        return jdbc.queryForObject(
            """
                INSERT INTO market.assets
                    (name, symbol, type, market_id, is_active, quote_currency_code, new_entry_enabled, listed_from, listed_until, created_at, updated_at)
                VALUES (?, ?, CAST(? AS asset_type), ?, ?, ?, ?, ?, ?, now(), now())
                RETURNING id
                """,
            Long.class, symbol + " Name", symbol, type, marketId, active, currency, active, Date.valueOf(listedFrom),
            listedUntil == null ? null : Date.valueOf(listedUntil));
    }

    private void createAlias(String providerSymbol, long assetId, String currencyCode, String sourceUnit, BigDecimal multiplier,
        LocalDate validFrom, LocalDate validTo) {
        jdbc.update("""
            INSERT INTO market.asset_provider_symbols
                (provider, provider_venue, provider_symbol, asset_id, currency_code, source_unit, price_multiplier, valid_from, valid_to)
            VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)
            """, TEST_PROVIDER, TEST_MIC, providerSymbol, assetId, currencyCode, sourceUnit, multiplier, Date.valueOf(validFrom),
            validTo == null ? null : Date.valueOf(validTo));
    }

    private void insertSession(LocalDate date, boolean open, Instant opensAt, Instant closesAt) {
        transaction.executeWithoutResult(status -> jdbc.update("""
            INSERT INTO market.market_sessions (market_id, trading_date, is_open, opens_at, closes_at, calendar_ref, import_batch_id)
            VALUES (?, ?, ?, ?, ?, 'test-calendar', ?)
            """, marketId, Date.valueOf(date), open, opensAt == null ? null : OffsetDateTime.ofInstant(opensAt, ZoneOffset.UTC),
            closesAt == null ? null : OffsetDateTime.ofInstant(closesAt, ZoneOffset.UTC), calendarBatchId));
    }

    private void insertQuote(long assetId, String currency, BigDecimal last) {
        transaction.executeWithoutResult(status -> jdbc.update("""
            INSERT INTO market.asset_quotes (asset_id, currency_code, last, updated_at)
            VALUES (?, ?, ?, now())
            """, assetId, currency, last));
    }

    private BigDecimal storedPrice(long assetId, LocalDate tradingDate) {
        var rows = jdbc.queryForList("SELECT close_price FROM market.asset_daily_prices WHERE asset_id = ? AND trading_date = ?",
            BigDecimal.class, assetId, Date.valueOf(tradingDate));
        return rows.isEmpty() ? null : rows.getFirst();
    }

    private Long storedBatchId(long assetId, LocalDate tradingDate) {
        var rows = jdbc.queryForList("SELECT import_batch_id FROM market.asset_daily_prices WHERE asset_id = ? AND trading_date = ?",
            Long.class, assetId, Date.valueOf(tradingDate));
        return rows.isEmpty() ? null : rows.getFirst();
    }

    private void insertStoredPrice(long assetId, LocalDate tradingDate, String currency, BigDecimal price, long batchId) {
        transaction.executeWithoutResult(status -> jdbc.update("""
            INSERT INTO market.asset_daily_prices (asset_id, trading_date, currency_code, close_price, import_batch_id)
            VALUES (?, ?, ?, ?, ?)
            """, assetId, Date.valueOf(tradingDate), currency, price, batchId));
    }

    private int dailyBatchCount() {
        return jdbc.queryForObject(
            "SELECT count(*) FROM market.data_import_batches WHERE dataset = 'DAILY_CLOSE' AND source = ? AND source_scope = ?",
            Integer.class, TEST_PROVIDER, TEST_MIC);
    }

    private long createUser() {
        long id = transaction.execute(status -> jdbc.queryForObject("""
            INSERT INTO account.users (email, password, is_enabled)
            VALUES (?, 'unused', true)
            RETURNING id
            """, Long.class, "daily-sync-" + UUID.randomUUID() + "@test.local"));
        userIds.add(id);
        return id;
    }

    private long createPortfolio(long userId) {
        long id = transaction.execute(status -> jdbc.queryForObject("""
            INSERT INTO investment.portfolios (name, user_id, archived, created_at, updated_at)
            VALUES ('Daily Sync Valuation Test', ?, false, now(), now())
            RETURNING id
            """, Long.class, userId));
        portfolioIds.add(id);
        return id;
    }

    private static void authenticate(long userId) {
        var user = new User("daily-sync@test.local", "unused");
        user.setId(userId);
        SecurityContextHolder.getContext().setAuthentication(UsernamePasswordAuthenticationToken.authenticated(user, null, List.of()));
    }

    private static String jsonResponse(LocalDate date, String sha256, String observationsJson) {
        return """
            {
              "source": "%s",
              "venue": "%s",
              "mode": "RETAINED_FIXTURE",
              "source_url": "https://example.test/%s.zip",
              "sha256": "%s",
              "trading_date": "%s",
              "observations": [%s]
            }
            """.formatted(TEST_PROVIDER, TEST_MIC, date, sha256, date, observationsJson);
    }

    private void cleanupTestMarket() {
        transaction.executeWithoutResult(status -> {
            for (var pId : portfolioIds) {
                jdbc.update("""
                    DELETE FROM investment.position_split_adjustments s USING investment.positions p
                    WHERE s.position_id = p.id AND p.portfolio_id = ?
                    """, pId);
                jdbc.update(
                    "DELETE FROM investment.trades t USING investment.positions p WHERE t.position_id = p.id AND p.portfolio_id = ?", pId);
                jdbc.update("DELETE FROM investment.positions WHERE portfolio_id = ?", pId);
                jdbc.update("DELETE FROM investment.portfolios WHERE id = ?", pId);
            }
            portfolioIds.clear();
            for (var uId : userIds) {
                jdbc.update("DELETE FROM account.users WHERE id = ?", uId);
            }
            userIds.clear();

            var existingMarketIds = jdbc.queryForList("SELECT id FROM market.markets WHERE code = ?", Long.class, TEST_MARKET);
            for (var mId : existingMarketIds) {
                jdbc.update("DELETE FROM market.asset_daily_prices p USING market.assets a WHERE p.asset_id = a.id AND a.market_id = ?",
                    mId);
                jdbc.update("DELETE FROM market.asset_quotes q USING market.assets a WHERE q.asset_id = a.id AND a.market_id = ?", mId);
                jdbc.update("DELETE FROM market.asset_action_coverage c USING market.assets a WHERE c.asset_id = a.id AND a.market_id = ?",
                    mId);
                jdbc.update("DELETE FROM market.asset_actions act USING market.assets a WHERE act.asset_id = a.id AND a.market_id = ?",
                    mId);
                jdbc.update("DELETE FROM market.asset_provider_symbols s USING market.assets a WHERE s.asset_id = a.id AND a.market_id = ?",
                    mId);
                jdbc.update("DELETE FROM market.market_sessions WHERE market_id = ?", mId);
                jdbc.update("DELETE FROM market.assets WHERE market_id = ?", mId);
                jdbc.update("DELETE FROM market.markets WHERE id = ?", mId);
            }
            jdbc.update("DELETE FROM market.data_import_batches WHERE source_scope IN (?, ?)", TEST_MIC, TEST_MARKET);
        });
    }
}
