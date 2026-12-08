package dev.canverse.stocks.market.daily;

import static org.assertj.core.api.Assertions.assertThat;

import dev.canverse.stocks.market.daily.DailyPriceSyncService.Outcome;
import java.io.IOException;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.sql.Date;
import java.time.Instant;
import java.time.LocalDate;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

/**
 * Opt-in end-to-end verification against a live fixture-mode Python market-collector and a restored
 * local V21 BIST database containing the reviewed December 2026 calendar.
 */
@SpringBootTest
@EnabledIfEnvironmentVariable(named = "MARKET_DAILY_E2E_COLLECTOR_URL", matches = ".+")
class DailyPriceCollectorE2ETests {

    @Autowired
    private DailyPriceSyncService syncService;
    @Autowired
    private JdbcTemplate jdbc;

    @DynamicPropertySource
    static void registerE2eProperties(DynamicPropertyRegistry registry) {
        registry.add("app.market-data.daily-sync.enabled", () -> "false");
        registry.add("app.market-data.daily-sync.collector-base-url", () -> System.getenv("MARKET_DAILY_E2E_COLLECTOR_URL"));
        registry.add("app.market-data.daily-sync.allow-fixtures", () -> "true");
        registry.add("app.market-data.daily-sync.markets.bist.enabled", () -> "false");
        registry.add("app.market-data.daily-sync.markets.bist.start-date", () -> "2026-12-02");
        registry.add("app.market-data.daily-sync.markets.bist.max-sessions-per-run", () -> "10");
    }

    @Test
    void verifiesRealCollectorAgainstRestoredV21BistHistoryAndDecemberFixtures() throws IOException {
        // Confirm schema stayed cleanly at V21 without extra sync-state tables.
        assertThat(jdbc.queryForObject("SELECT max(version::int) FROM public.flyway_schema_history WHERE success", Integer.class))
            .isEqualTo(21);
        assertThat(
            jdbc.queryForObject("SELECT count(*) FROM market.asset_daily_prices WHERE trading_date <= DATE '2026-12-01'", Long.class))
            .isEqualTo(1_337_159L);

        var now = Instant.parse("2026-12-08T16:00:00Z"); // 19:00 Europe/Istanbul

        // 1. Repeated imports of retained historical sessions (pre/post rename, half-day, last archive day) match bit-for-bit.
        var preRename = syncService.syncSession("BIST", LocalDate.of(2025, 11, 21), now);
        assertThat(preRename.outcome()).isEqualTo(Outcome.UNCHANGED);
        assertThat(preRename.pricedCount()).isEqualTo(617);
        assertThat(preRename.suspendedCount()).isEqualTo(2);
        assertThat(preRename.noTradeCount()).isEqualTo(2);

        var postRename = syncService.syncSession("BIST", LocalDate.of(2025, 11, 24), now);
        assertThat(postRename.outcome()).isEqualTo(Outcome.UNCHANGED);
        assertThat(postRename.pricedCount()).isEqualTo(617);

        var halfDay = syncService.syncSession("BIST", LocalDate.of(2026, 3, 19), now);
        assertThat(halfDay.outcome()).isEqualTo(Outcome.UNCHANGED);
        assertThat(halfDay.pricedCount()).isEqualTo(634);

        var dec1 = syncService.syncSession("BIST", LocalDate.of(2026, 12, 1), now);
        assertThat(dec1.outcome()).isEqualTo(Outcome.UNCHANGED);
        assertThat(dec1.pricedCount()).isEqualTo(662);
        assertThat(dec1.suspendedCount()).isEqualTo(3);
        assertThat(dec1.noTradeCount()).isEqualTo(2);

        // 2. Catch-up recovers Dec 8, 7, 4, 3, 2 (newest-first) and skips Dec 5-6 weekend.
        var caughtUp = syncService.syncDueSessions("BIST", now);
        assertThat(caughtUp).extracting(DailyPriceSyncService.SessionSyncResult::tradingDate)
            .containsExactly(LocalDate.of(2026, 12, 8), LocalDate.of(2026, 12, 7), LocalDate.of(2026, 12, 4), LocalDate.of(2026, 12, 3),
                LocalDate.of(2026, 12, 2));
        assertThat(caughtUp).extracting(DailyPriceSyncService.SessionSyncResult::outcome).containsOnly(Outcome.ACCEPTED);
        assertThat(caughtUp.get(0).pricedCount()).isZero();
        assertThat(caughtUp.get(0).noTradeCount()).isEqualTo(667);
        assertThat(caughtUp.get(1).pricedCount()).isEqualTo(662);
        assertThat(caughtUp.get(4).pricedCount()).isEqualTo(662);

        // 3. Re-running due-session sync is now a complete no-op.
        assertThat(syncService.syncDueSessions("BIST", now)).isEmpty();

        // 4. Verify exact historical & newly synced decimal values and preservation of quotes/history.
        assertThat(
            jdbc.queryForObject("SELECT count(*) FROM market.asset_daily_prices WHERE trading_date <= DATE '2026-12-01'", Long.class))
            .isEqualTo(1_337_159L);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM market.asset_daily_prices", Long.class)).isEqualTo(1_337_159L + 4L * 662L);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM market.asset_quotes", Long.class)).isZero();

        assertThat(closePrice("THYAO", LocalDate.of(2026, 12, 7))).isEqualByComparingTo("319.25");
        assertThat(closePrice("ISBTR", LocalDate.of(2026, 12, 7))).isEqualByComparingTo("368067.5");
        assertThat(closePrice("APX30", LocalDate.of(2026, 12, 7))).isEqualByComparingTo("34.6");
        assertThat(closePrice("APX30", LocalDate.of(2026, 3, 19))).isEqualByComparingTo("36.05");
        assertThat(closePrice("TRENJ", LocalDate.of(2025, 11, 21))).isEqualByComparingTo("81.65");
        assertThat(closePrice("TRENJ", LocalDate.of(2025, 11, 24))).isEqualByComparingTo("75.45");

        // 5. Optional conflict check if a temporary writable fixture copy and conflict ZIP are supplied.
        var fixtureDir = System.getenv("MARKET_DAILY_E2E_FIXTURE_DIR");
        var conflictZip = System.getenv("MARKET_DAILY_E2E_CONFLICT_ZIP");
        if (fixtureDir != null && !fixtureDir.isBlank() && conflictZip != null && !conflictZip.isBlank()) {
            var target = Path.of(fixtureDir, "thb202612031.zip");
            var backup = Files.createTempFile("thb202612031-orig-", ".zip");
            var beforeCount = jdbc.queryForObject("SELECT count(*) FROM market.data_import_batches", Long.class);
            var originalPrices = jdbc.queryForList(
                "SELECT asset_id, close_price FROM market.asset_daily_prices WHERE trading_date = DATE '2026-12-03' ORDER BY asset_id");
            Files.copy(target, backup, StandardCopyOption.REPLACE_EXISTING);
            try {
                Files.copy(Path.of(conflictZip), target, StandardCopyOption.REPLACE_EXISTING);
                var conflict = syncService.syncSession("BIST", LocalDate.of(2026, 12, 3), now);
                assertThat(conflict.outcome()).isEqualTo(Outcome.CONFLICT);
                assertThat(jdbc.queryForObject("SELECT count(*) FROM market.data_import_batches", Long.class)).isEqualTo(beforeCount);
                assertThat(jdbc.queryForList(
                    "SELECT asset_id, close_price FROM market.asset_daily_prices WHERE trading_date = DATE '2026-12-03' ORDER BY asset_id"))
                    .isEqualTo(originalPrices);
            } finally {
                Files.copy(backup, target, StandardCopyOption.REPLACE_EXISTING);
                Files.deleteIfExists(backup);
            }
        }
    }

    private BigDecimal closePrice(String symbol, LocalDate date) {
        return jdbc.queryForObject("""
            SELECT p.close_price
            FROM market.asset_daily_prices p
            JOIN market.assets a ON a.id = p.asset_id
            JOIN market.markets m ON m.id = a.market_id
            WHERE m.code = 'BIST' AND a.symbol = ? AND p.trading_date = ?
            """, BigDecimal.class, symbol, Date.valueOf(date));
    }
}
