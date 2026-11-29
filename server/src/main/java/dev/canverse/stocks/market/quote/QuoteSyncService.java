package dev.canverse.stocks.market.quote;

import static dev.canverse.stocks.common.TimingUtils.elapsedMs;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import dev.canverse.stocks.common.DecimalMath;
import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.Duration;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import lombok.extern.slf4j.Slf4j;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

@Slf4j
@Service
public class QuoteSyncService {

    private static final String JOB_NAME = "market_price_sync";

    private final MarketQuoteFetcher quoteFetcher;
    private final JdbcTemplate jdbcTemplate;
    private final TransactionTemplate transactionTemplate;
    private final Cache<String, Map<String, Long>> assetCache;

    public QuoteSyncService(MarketQuoteFetcher quoteFetcher, JdbcTemplate jdbcTemplate, TransactionTemplate transactionTemplate) {
        this.quoteFetcher = quoteFetcher;
        this.jdbcTemplate = jdbcTemplate;
        this.transactionTemplate = transactionTemplate;
        this.assetCache = Caffeine.newBuilder().expireAfterWrite(Duration.ofHours(24)).build();
    }

    public void sync(String marketCode, int minQuotes) {
        long startNanos = System.nanoTime();
        var code = marketCode.toUpperCase(Locale.ROOT);

        try {
            var assetIdsBySymbol = assetCache.get(code, this::fetchAssetIds);

            if (assetIdsBySymbol == null || assetIdsBySymbol.isEmpty()) {
                log.atWarn()
                    .addKeyValue("event", "market_data_update_completed")
                    .addKeyValue("job", JOB_NAME)
                    .addKeyValue("market", code)
                    .addKeyValue("outcome", "skipped")
                    .addKeyValue("reason", "no_assets")
                    .addKeyValue("durationMs", elapsedMs(startNanos))
                    .log("Market price sync skipped");
                return;
            }

            var heldSymbols = fetchHeldSymbols(code);
            var quotes = quoteFetcher.fetchForPricing(code, minQuotes, heldSymbols);
            if (quotes.isEmpty()) {
                log.atError()
                    .addKeyValue("event", "market_data_update_failed")
                    .addKeyValue("job", JOB_NAME)
                    .addKeyValue("market", code)
                    .addKeyValue("outcome", "failed")
                    .addKeyValue("reason", "no_quotes")
                    .addKeyValue("durationMs", elapsedMs(startNanos))
                    .log("Market price sync failed");
                return;
            }

            var quotesToStore = quotes.stream().map(q -> {
                var id = assetIdsBySymbol.get(q.symbol());
                if (id == null) {
                    return null;
                }

                return new AssetQuote(q.currencyCode(), q.last(), q.previousClose(), Timestamp.from(q.updatedAt()), id);
            }).filter(Objects::nonNull).toList();

            if (quotesToStore.isEmpty()) {
                log.atWarn()
                    .addKeyValue("event", "market_data_update_completed")
                    .addKeyValue("job", JOB_NAME)
                    .addKeyValue("market", code)
                    .addKeyValue("processedCount", quotes.size())
                    .addKeyValue("succeededCount", 0)
                    .addKeyValue("failedCount", quotes.size())
                    .addKeyValue("outcome", "skipped")
                    .addKeyValue("reason", "no_matching_assets")
                    .addKeyValue("durationMs", elapsedMs(startNanos))
                    .log("Market price sync matched no assets");
                return;
            }

            transactionTemplate.executeWithoutResult(status -> upsertQuotes(quotesToStore));

            log.atInfo()
                .addKeyValue("event", "market_data_update_completed")
                .addKeyValue("job", JOB_NAME)
                .addKeyValue("market", code)
                .addKeyValue("processedCount", quotes.size())
                .addKeyValue("succeededCount", quotesToStore.size())
                .addKeyValue("failedCount", quotes.size() - quotesToStore.size())
                .addKeyValue("durationMs", elapsedMs(startNanos))
                .addKeyValue("outcome", "success")
                .log("Market price sync completed");
        } catch (Exception ex) {
            log.atError()
                .addKeyValue("event", "market_data_update_failed")
                .addKeyValue("job", JOB_NAME)
                .addKeyValue("market", code)
                .addKeyValue("outcome", "failed")
                .addKeyValue("durationMs", elapsedMs(startNanos))
                .setCause(ex)
                .log("Market price sync failed unexpectedly");
            throw ex;
        }
    }

    public void evictAssetCache(String marketCode) {
        assetCache.invalidate(marketCode.toUpperCase(Locale.ROOT));
    }

    private Map<String, Long> fetchAssetIds(String marketCode) {
        return jdbcTemplate.query("""
                SELECT i.symbol, i.id
                FROM market.assets i
                JOIN market.markets m ON i.market_id = m.id
                WHERE m.code = ?
            """, ps -> ps.setString(1, marketCode), rs -> {
            var map = new HashMap<String, Long>();
            while (rs.next()) {
                map.put(rs.getString("symbol"), rs.getLong("id"));
            }
            return map;
        });
    }

    private Set<String> fetchHeldSymbols(String marketCode) {
        return new HashSet<>(jdbcTemplate.queryForList("""
                SELECT DISTINCT i.symbol
                FROM investment.positions p
                JOIN market.assets i ON i.id = p.asset_id
                JOIN market.markets m ON m.id = i.market_id
                WHERE m.code = ?
                  AND p.quantity > 0
            """, String.class, marketCode));
    }

    private void upsertQuotes(List<AssetQuote> quotesToStore) {
        var args = quotesToStore.stream().map(quote -> {
            var change = quote.last().subtract(quote.previousClose());
            var percent = DecimalMath.divide(change.multiply(BigDecimal.valueOf(100)), quote.previousClose());

            return new Object[]{quote.assetId(), quote.currencyCode(), quote.last(), quote.previousClose(), change, percent,
                quote.updatedAt()};
        }).toList();

        jdbcTemplate.batchUpdate("""
                INSERT INTO market.asset_quotes (
                    asset_id,
                    currency_code,
                    last,
                    previous_close,
                    daily_change,
                    daily_change_percent,
                    updated_at
                ) VALUES (?, ?, ?, ?, ?, ?, ?)
                ON CONFLICT (asset_id, currency_code)
                DO UPDATE SET
                    last = EXCLUDED.last,
                    previous_close = EXCLUDED.previous_close,
                    daily_change = EXCLUDED.daily_change,
                    daily_change_percent = EXCLUDED.daily_change_percent,
                    updated_at = EXCLUDED.updated_at
                WHERE EXCLUDED.updated_at > market.asset_quotes.updated_at
                   OR (
                       EXCLUDED.updated_at = market.asset_quotes.updated_at
                       AND (
                           market.asset_quotes.last IS DISTINCT FROM EXCLUDED.last
                           OR market.asset_quotes.previous_close
                               IS DISTINCT FROM EXCLUDED.previous_close
                       )
                   )
            """, args);
    }
}
