package dev.canverse.stocks.market.daily;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.sun.net.httpserver.HttpServer;
import dev.canverse.stocks.market.daily.DailyPriceCollectorClient.DailyPriceResponse;
import dev.canverse.stocks.market.daily.DailyPriceCollectorClient.Observation;
import dev.canverse.stocks.market.daily.DailyPriceCollectorClient.ObservationStatus;
import dev.canverse.stocks.market.daily.DailyPriceRepository.MarketInfo;
import dev.canverse.stocks.market.daily.DailyPriceRepository.MarketSession;
import dev.canverse.stocks.market.daily.DailyPriceSyncProperties.MarketSyncConfig;
import dev.canverse.stocks.market.daily.DailyPriceSyncService.Outcome;
import java.io.IOException;
import java.math.BigDecimal;
import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;
import org.springframework.scheduling.TaskScheduler;
import org.springframework.scheduling.support.CronTrigger;
import org.springframework.web.client.RestClient;

class DailyPriceSyncUnitTests {

    private static final ZoneId ISTANBUL = ZoneId.of("Europe/Istanbul");
    private static final LocalTime AVAILABLE_AFTER = LocalTime.of(18, 30);
    private static final String SHA = "a".repeat(64);
    private static final MarketInfo BIST = new MarketInfo(3L, "BIST", "XIST", "Europe/Istanbul", true);
    private static final MarketSyncConfig BIST_CONFIG = new MarketSyncConfig(true, "0 30 18,19,20,21 * * MON-FRI", AVAILABLE_AFTER,
        "BIST_THB", "bist", List.of("STOCK", "ETF"), LocalDate.of(2015, 11, 30), 10);

    @Test
    void sessionEligibilityRespectsOpenFlagAvailableAfterAndExplicitCloseTime() {
        var today = LocalDate.of(2026, 12, 7);
        var closed = new MarketSession(today, false, null, null);
        var dateOnlyToday = new MarketSession(today, true, null, null);
        var dateOnlyYesterday = new MarketSession(today.minusDays(1), true, null, null);
        var halfDay = new MarketSession(today, true, Instant.parse("2026-12-07T06:40:00Z"), Instant.parse("2026-12-07T09:40:00Z"));

        var morning = Instant.parse("2026-12-07T07:00:00Z"); // 10:00 Istanbul
        var afterHalfDay = Instant.parse("2026-12-07T10:00:00Z"); // 13:00 Istanbul
        var beforeAvailable = Instant.parse("2026-12-07T15:29:59Z"); // 18:29:59 Istanbul
        var atAvailable = Instant.parse("2026-12-07T15:30:00Z"); // 18:30:00 Istanbul

        assertThat(closed.isEligibleAt(atAvailable, ISTANBUL, AVAILABLE_AFTER)).isFalse();
        assertThat(dateOnlyYesterday.isEligibleAt(morning, ISTANBUL, AVAILABLE_AFTER)).isTrue();
        assertThat(dateOnlyToday.isEligibleAt(beforeAvailable, ISTANBUL, AVAILABLE_AFTER)).isFalse();
        assertThat(dateOnlyToday.isEligibleAt(atAvailable, ISTANBUL, AVAILABLE_AFTER)).isTrue();
        assertThat(halfDay.isEligibleAt(morning, ISTANBUL, AVAILABLE_AFTER)).isFalse();
        assertThat(halfDay.isEligibleAt(afterHalfDay, ISTANBUL, AVAILABLE_AFTER)).isTrue();
        assertThat(new MarketSession(today.plusDays(1), true, null, null).isEligibleAt(atAvailable, ISTANBUL, AVAILABLE_AFTER)).isFalse();
    }

    @Test
    void normalizePricePreservesExactDecimalsAndRejectsInvalidValues() {
        var whole = DailyPriceImportService.normalizePrice(new BigDecimal("100.00"), BigDecimal.ONE);
        assertThat(whole).contains(new BigDecimal("100"));
        assertThat(whole.orElseThrow().scale()).isZero();

        assertThat(DailyPriceImportService.normalizePrice(new BigDecimal("319.2500"), BigDecimal.ONE)).contains(new BigDecimal("319.25"));
        assertThat(DailyPriceImportService.normalizePrice(new BigDecimal("0.123456789012345678"), BigDecimal.ONE))
            .contains(new BigDecimal("0.123456789012345678"));
        assertThat(DailyPriceImportService.normalizePrice(new BigDecimal("1234.50"), new BigDecimal("0.01")))
            .contains(new BigDecimal("12.345"));

        // Scale exceeding 18 after multiplier is rejected rather than silently rounded.
        assertThat(DailyPriceImportService.normalizePrice(new BigDecimal("0.123456789012345678"), new BigDecimal("0.01"))).isEmpty();
        assertThat(DailyPriceImportService.normalizePrice(BigDecimal.ZERO, BigDecimal.ONE)).isEmpty();
        assertThat(DailyPriceImportService.normalizePrice(new BigDecimal("-1.5"), BigDecimal.ONE)).isEmpty();
        assertThat(DailyPriceImportService.normalizePrice(BigDecimal.TEN.pow(20), BigDecimal.ONE)).isEmpty();
        assertThat(DailyPriceImportService.normalizePrice(null, BigDecimal.ONE)).isEmpty();
    }

    @Test
    void validateResponseEnforcesContractAndFixturePolicy() {
        var date = LocalDate.of(2026, 12, 1);
        var serviceDisallowingFixtures = new DailyPriceSyncService(null, null, null,
            properties(URI.create("http://localhost:8081"), false));
        var serviceAllowingFixtures = new DailyPriceSyncService(null, null, null, properties(URI.create("http://localhost:8081"), true));

        var validHttp = response(date, "BIST_THB", "XIST", "HTTP", OffsetDateTime.of(2026, 12, 1, 15, 30, 0, 0, ZoneOffset.UTC));
        var validFixture = response(date, "BIST_THB", "XIST", "RETAINED_FIXTURE", null);

        assertThat(serviceDisallowingFixtures.validateResponse(validHttp, BIST, BIST_CONFIG, date)).isNull();
        assertThat(serviceDisallowingFixtures.validateResponse(validFixture, BIST, BIST_CONFIG, date)).isEqualTo("fixture_mode_disallowed");
        assertThat(serviceAllowingFixtures.validateResponse(validFixture, BIST, BIST_CONFIG, date)).isNull();

        assertThat(serviceAllowingFixtures.validateResponse(response(date.plusDays(1), "BIST_THB", "XIST", "HTTP", validHttp.retrievedAt()),
            BIST, BIST_CONFIG, date)).isEqualTo("trading_date_mismatch");
        assertThat(serviceAllowingFixtures.validateResponse(response(date, "OTHER", "XIST", "HTTP", validHttp.retrievedAt()), BIST,
            BIST_CONFIG, date)).isEqualTo("source_mismatch");
        assertThat(serviceAllowingFixtures.validateResponse(response(date, "BIST_THB", "XNAS", "HTTP", validHttp.retrievedAt()), BIST,
            BIST_CONFIG, date)).isEqualTo("venue_mismatch");
        assertThat(serviceAllowingFixtures.validateResponse(response(date, "BIST_THB", "XIST", "HTTP", null), BIST, BIST_CONFIG, date))
            .isEqualTo("missing_retrieved_at");
        assertThat(serviceAllowingFixtures.validateResponse(new DailyPriceResponse("BIST_THB", "XIST", "HTTP",
            "https://example.test/thb.zip", "not-a-sha", validHttp.retrievedAt(), date, validHttp.observations()), BIST, BIST_CONFIG, date))
            .isEqualTo("invalid_sha256");
    }

    @Test
    void httpExchangeClientDeserializesExactDecimalsAndMakesSingleRequestPerSession() throws IOException {
        var calls = new AtomicInteger();
        var server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/bist/daily-prices", exchange -> {
            assertThat(exchange.getRequestURI().getQuery()).isEqualTo("date=2026-12-01");
            int call = calls.incrementAndGet();
            byte[] payload;
            int status;
            if (call == 1) {
                status = 502;
                payload = """
                    {"detail":{"code":"source_transport","message":"Temporary upstream error","trading_date":"2026-12-01"}}
                    """.getBytes(StandardCharsets.UTF_8);
            } else {
                status = 200;
                payload = """
                    {
                      "source": "BIST_THB",
                      "venue": "XIST",
                      "mode": "RETAINED_FIXTURE",
                      "source_url": "https://www.borsaistanbul.com/data/thb/2026/12/thb202612011.zip",
                      "sha256": "%s",
                      "trading_date": "2026-12-01",
                      "observations": [
                        {"source_code": "THYAO.E", "status": "OFFICIAL_CLOSE", "raw_close": "319.250000000000000001"},
                        {"source_code": "TERA.E", "status": "SUSPENDED"},
                        {"source_code": "ISATR.E", "status": "NO_TRADE"}
                      ]
                    }
                    """.formatted(SHA).getBytes(StandardCharsets.UTF_8);
            }
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(status, payload.length);
            exchange.getResponseBody().write(payload);
            exchange.close();
        });
        server.start();
        try {
            var baseUri = URI.create("http://127.0.0.1:" + server.getAddress().getPort());
            var props = properties(baseUri, true);
            var client = new DailyPriceSyncConfiguration().dailyPriceCollectorClient(RestClient.builder(), props);
            var repository = mock(DailyPriceRepository.class);
            var importer = mock(DailyPriceImportService.class);
            var date = LocalDate.of(2026, 12, 1);
            var now = Instant.parse("2026-12-01T16:00:00Z");

            when(repository.findMarket("BIST")).thenReturn(Optional.of(BIST));
            when(repository.findSession(3L, date)).thenReturn(Optional.of(new MarketSession(date, true, null, null)));
            when(importer.importSession(any(), any(), any(), any())).thenAnswer(invocation -> {
                DailyPriceResponse captured = invocation.getArgument(2);
                assertThat(captured.observations()).hasSize(3);
                assertThat(captured.observations().getFirst().rawClose()).isEqualByComparingTo("319.250000000000000001");
                assertThat(captured.observations().getFirst().rawClose().toPlainString()).isEqualTo("319.250000000000000001");
                assertThat(captured.observations().get(1).status()).isEqualTo(ObservationStatus.SUSPENDED);
                assertThat(captured.observations().get(1).rawClose()).isNull();
                assertThat(captured.observations().get(2).status()).isEqualTo(ObservationStatus.NO_TRADE);
                return DailyPriceImportService.ImportResult.accepted(42L, 1, 1, 1);
            });

            var sync = new DailyPriceSyncService(client, repository, importer, props);

            // First call fails once without immediate HTTP retry and does not stop subsequent sessions.
            var failed = sync.syncSession("BIST", date, now);
            assertThat(calls.get()).isEqualTo(1);
            assertThat(failed.outcome()).isEqualTo(Outcome.ACQUISITION_FAILED);
            assertThat(failed.reason()).isEqualTo("source_transport");
            assertThat(failed.stopRun()).isFalse();

            // Subsequent scheduled run succeeds and preserves exact 18-decimal precision.
            var accepted = sync.syncSession("BIST", date, now);
            assertThat(calls.get()).isEqualTo(2);
            assertThat(accepted.outcome()).isEqualTo(Outcome.ACCEPTED);
            assertThat(accepted.batchId()).isEqualTo(42L);
            assertThat(accepted.pricedCount()).isEqualTo(1);
            assertThat(accepted.suspendedCount()).isEqualTo(1);
            assertThat(accepted.noTradeCount()).isEqualTo(1);
        } finally {
            server.stop(0);
        }
    }

    @Test
    void rateLimitAndLiveAcquisitionDisabledStopCurrentRunImmediately() throws IOException {
        var calls = new AtomicInteger();
        var server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/bist/daily-prices", exchange -> {
            int call = calls.incrementAndGet();
            byte[] payload;
            int status;
            if (call == 1) {
                status = 503;
                payload = """
                    {"detail":{"code":"live_acquisition_disabled","message":"Disabled","trading_date":"2026-12-01"}}
                    """.getBytes(StandardCharsets.UTF_8);
            } else if (call == 2) {
                status = 503;
                exchange.getResponseHeaders().add("Retry-After", "60");
                payload = """
                    {"detail":{"code":"source_rate_limited","message":"Rate limited","trading_date":"2026-12-02"}}
                    """.getBytes(StandardCharsets.UTF_8);
            } else {
                status = 429;
                exchange.getResponseHeaders().add("Retry-After", "120");
                payload = """
                    {"detail":{"code":"source_rate_limited","message":"Too many requests","trading_date":"2026-12-03"}}
                    """.getBytes(StandardCharsets.UTF_8);
            }
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(status, payload.length);
            exchange.getResponseBody().write(payload);
            exchange.close();
        });
        server.start();
        try {
            var baseUri = URI.create("http://127.0.0.1:" + server.getAddress().getPort());
            var props = properties(baseUri, true);
            var client = new DailyPriceSyncConfiguration().dailyPriceCollectorClient(RestClient.builder(), props);
            var repository = mock(DailyPriceRepository.class);
            var importer = mock(DailyPriceImportService.class);
            var now = Instant.parse("2026-12-04T16:00:00Z");

            when(repository.findMarket("BIST")).thenReturn(Optional.of(BIST));
            when(repository.findSession(3L, LocalDate.of(2026, 12, 1)))
                .thenReturn(Optional.of(new MarketSession(LocalDate.of(2026, 12, 1), true, null, null)));
            when(repository.findSession(3L, LocalDate.of(2026, 12, 2)))
                .thenReturn(Optional.of(new MarketSession(LocalDate.of(2026, 12, 2), true, null, null)));
            when(repository.findSession(3L, LocalDate.of(2026, 12, 3)))
                .thenReturn(Optional.of(new MarketSession(LocalDate.of(2026, 12, 3), true, null, null)));

            var sync = new DailyPriceSyncService(client, repository, importer, props);

            var disabled = sync.syncSession("BIST", LocalDate.of(2026, 12, 1), now);
            assertThat(disabled.outcome()).isEqualTo(Outcome.ACQUISITION_FAILED);
            assertThat(disabled.reason()).isEqualTo("live_acquisition_disabled");
            assertThat(disabled.stopRun()).isTrue();
            assertThat(calls.get()).isEqualTo(1);

            var rateLimited503 = sync.syncSession("BIST", LocalDate.of(2026, 12, 2), now);
            assertThat(rateLimited503.outcome()).isEqualTo(Outcome.ACQUISITION_FAILED);
            assertThat(rateLimited503.reason()).isEqualTo("source_rate_limited");
            assertThat(rateLimited503.stopRun()).isTrue();
            assertThat(calls.get()).isEqualTo(2);

            var rateLimited429 = sync.syncSession("BIST", LocalDate.of(2026, 12, 3), now);
            assertThat(rateLimited429.outcome()).isEqualTo(Outcome.ACQUISITION_FAILED);
            assertThat(rateLimited429.reason()).isEqualTo("source_rate_limited");
            assertThat(rateLimited429.stopRun()).isTrue();
            assertThat(calls.get()).isEqualTo(3);
        } finally {
            server.stop(0);
        }
    }

    @Test
    void schedulerSchedulesOnlyWhenGloballyAndPerMarketEnabled() {
        var scheduler = mock(TaskScheduler.class);
        var repository = mock(DailyPriceRepository.class);
        var sync = mock(DailyPriceSyncService.class);

        var disabledProps = new DailyPriceSyncProperties(false, URI.create("http://127.0.0.1:8081"), Duration.ofSeconds(3),
            Duration.ofSeconds(12), false, Map.of("bist", BIST_CONFIG));
        new DailyPriceSyncScheduler(scheduler, disabledProps, repository, sync).scheduleAll();
        verify(scheduler, never()).schedule(any(Runnable.class), any(CronTrigger.class));

        when(repository.findMarket("BIST")).thenReturn(Optional.of(BIST));
        var enabledProps = new DailyPriceSyncProperties(true, URI.create("http://127.0.0.1:8081"), Duration.ofSeconds(3),
            Duration.ofSeconds(12), false, Map.of("bist", BIST_CONFIG));
        new DailyPriceSyncScheduler(scheduler, enabledProps, repository, sync).scheduleAll();
        verify(scheduler).schedule(any(Runnable.class), any(CronTrigger.class));
    }

    private static DailyPriceSyncProperties properties(URI baseUri, boolean allowFixtures) {
        return new DailyPriceSyncProperties(false, baseUri, Duration.ofSeconds(2), Duration.ofSeconds(5), allowFixtures,
            Map.of("bist", BIST_CONFIG));
    }

    private static DailyPriceResponse response(LocalDate date, String source, String venue, String mode, OffsetDateTime retrievedAt) {
        return new DailyPriceResponse(source, venue, mode, "https://www.borsaistanbul.com/data/thb/2026/12/thb202612011.zip", SHA,
            retrievedAt, date, List.of(new Observation("THYAO.E", ObservationStatus.OFFICIAL_CLOSE, new BigDecimal("319.25"))));
    }
}
