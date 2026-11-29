package dev.canverse.stocks.market.asset;

import static dev.canverse.stocks.common.TimingUtils.elapsedMs;

import dev.canverse.stocks.market.MarketRepository;
import dev.canverse.stocks.market.quote.MarketQuoteFetcher;
import dev.canverse.stocks.market.quote.QuoteSyncService;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

@Slf4j
@Service
@RequiredArgsConstructor
public class AssetDiscoveryService {

    private static final String JOB_NAME = "market_asset_discovery";

    private final MarketQuoteFetcher quoteFetcher;
    private final MarketRepository marketRepository;
    private final AssetRepository assetRepository;
    private final QuoteSyncService priceSyncService;

    public void sync(String marketCode, int minQuotes) {
        long startNanos = System.nanoTime();
        var code = marketCode.toUpperCase(Locale.ROOT);

        try {
            var market = marketRepository.findByCode(code);
            if (market == null) {
                log.atError()
                    .addKeyValue("event", "scheduled_job_failed")
                    .addKeyValue("job", JOB_NAME)
                    .addKeyValue("market", code)
                    .addKeyValue("outcome", "failed")
                    .addKeyValue("reason", "market_not_found")
                    .addKeyValue("durationMs", elapsedMs(startNanos))
                    .log("Market asset discovery failed");
                return;
            }

            if (!Set.of("BIST", "NASDAQ", "NYSE").contains(code)) {
                log.atWarn()
                    .addKeyValue("event", "scheduled_job_completed")
                    .addKeyValue("job", JOB_NAME)
                    .addKeyValue("market", code)
                    .addKeyValue("outcome", "skipped")
                    .addKeyValue("reason", "unsupported_market")
                    .addKeyValue("durationMs", elapsedMs(startNanos))
                    .log("Market asset discovery skipped");
                return;
            }

            var quotes = quoteFetcher.fetchForDiscovery(code, minQuotes);
            if (quotes.isEmpty()) {
                log.atError()
                    .addKeyValue("event", "scheduled_job_failed")
                    .addKeyValue("job", JOB_NAME)
                    .addKeyValue("market", code)
                    .addKeyValue("outcome", "failed")
                    .addKeyValue("reason", "no_quotes")
                    .addKeyValue("durationMs", elapsedMs(startNanos))
                    .log("Market asset discovery failed");
                return;
            }

            var existingSymbols = new HashSet<>(assetRepository.listSymbolsByMarketId(market.getId()));

            var newAssets = quotes.stream()
                .filter(q -> !existingSymbols.contains(q.symbol()))
                .map(q -> new Asset(q.name(), q.symbol(), Asset.AssetType.STOCK, market))
                .toList();

            if (!newAssets.isEmpty()) {
                assetRepository.saveAll(newAssets);
                priceSyncService.evictAssetCache(code);
            }

            log.atInfo()
                .addKeyValue("event", "scheduled_job_completed")
                .addKeyValue("job", JOB_NAME)
                .addKeyValue("market", code)
                .addKeyValue("processedCount", quotes.size())
                .addKeyValue("succeededCount", newAssets.size())
                .addKeyValue("failedCount", 0)
                .addKeyValue("durationMs", elapsedMs(startNanos))
                .addKeyValue("outcome", "success")
                .log("Market asset discovery completed");
        } catch (Exception ex) {
            log.atError()
                .addKeyValue("event", "scheduled_job_failed")
                .addKeyValue("job", JOB_NAME)
                .addKeyValue("market", code)
                .addKeyValue("outcome", "failed")
                .addKeyValue("durationMs", elapsedMs(startNanos))
                .setCause(ex)
                .log("Market asset discovery failed unexpectedly");
            throw ex;
        }
    }
}
