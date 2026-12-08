package dev.canverse.stocks.market.daily;

import dev.canverse.stocks.market.daily.DailyPriceCollectorClient.DailyPriceResponse;
import dev.canverse.stocks.market.daily.DailyPriceRepository.AssetAlias;
import dev.canverse.stocks.market.daily.DailyPriceRepository.BatchMetadata;
import dev.canverse.stocks.market.daily.DailyPriceRepository.MarketInfo;
import dev.canverse.stocks.market.daily.DailyPriceRepository.ResolvedClose;
import dev.canverse.stocks.market.daily.DailyPriceRepository.StoredPrice;
import dev.canverse.stocks.market.daily.DailyPriceSyncProperties.MarketSyncConfig;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
class DailyPriceImportService {

    static final String MAPPING_REVISION = "market-collector-v1";
    private static final BigDecimal MAX_EXCLUSIVE_PRICE = BigDecimal.TEN.pow(20);
    private static final int MAX_PRICE_SCALE = 18;
    private static final int SAMPLE_LIMIT = 5;

    private final DailyPriceRepository repository;

    @Transactional
    public ImportResult importSession(MarketInfo market, MarketSyncConfig config, DailyPriceResponse response, Instant receivedAt) {
        repository.lockMarketDataImport();

        var tradingDate = response.tradingDate();
        var session = repository.findSession(market.id(), tradingDate).orElse(null);
        if (session == null || !session.isEligibleAt(receivedAt, market.zoneId(), config.availableAfter())) {
            return ImportResult.rejected("session_not_eligible", 0, List.of());
        }

        var missingCatalog = repository.findListedAssetsWithoutAlias(market.id(), config.provider(), market.mic(), tradingDate,
            config.assetTypes());
        if (!missingCatalog.isEmpty()) {
            return ImportResult.rejected("incomplete_catalog", missingCatalog.size(), sample(missingCatalog));
        }

        var validAliases = repository.findValidAliases(config.provider(), market.mic(), market.id(), tradingDate);
        var assetTypes = Set.copyOf(config.assetTypes());
        var aliasesBySymbol = new HashMap<String, AssetAlias>(validAliases.size());
        var expectedSymbols = new TreeSet<String>();
        var expectedAssetIds = new HashSet<Long>();
        var issues = new ArrayList<String>();

        for (var alias : validAliases) {
            aliasesBySymbol.put(alias.providerSymbol(), alias);
            if (assetTypes.contains(alias.assetType()) && alias.isWithinListingDates(tradingDate)) {
                expectedSymbols.add(alias.providerSymbol());
                if (!expectedAssetIds.add(alias.assetId())) {
                    issues.add("duplicate_alias_asset:" + alias.providerSymbol());
                }
            }
        }

        var seenSymbols = new HashSet<String>(response.observations().size());
        var seenAssetIds = new HashSet<Long>(response.observations().size());
        var resolvedCloses = new LinkedHashMap<Long, ResolvedClose>();
        var symbolByAssetId = new HashMap<Long, String>(response.observations().size());
        int suspendedCount = 0;
        int noTradeCount = 0;

        for (var observation : response.observations()) {
            if (observation == null || observation.sourceCode() == null || observation.sourceCode().isBlank()
                || observation.status() == null) {
                issues.add("invalid_observation");
                continue;
            }
            var code = observation.sourceCode();
            if (!seenSymbols.add(code)) {
                issues.add("duplicate_symbol:" + code);
                continue;
            }
            var alias = aliasesBySymbol.get(code);
            if (alias == null) {
                issues.add("unmapped:" + code);
                continue;
            }
            if (!assetTypes.contains(alias.assetType())) {
                issues.add("unsupported_type:" + code);
                continue;
            }
            if (!alias.isWithinListingDates(tradingDate)) {
                issues.add("outside_listing:" + code);
                continue;
            }
            if (!seenAssetIds.add(alias.assetId())) {
                issues.add("duplicate_asset:" + code);
                continue;
            }
            symbolByAssetId.put(alias.assetId(), code);

            switch (observation.status()) {
                case OFFICIAL_CLOSE -> {
                    var normalized = normalizePrice(observation.rawClose(), alias.priceMultiplier());
                    if (normalized.isEmpty()) {
                        issues.add("invalid_price:" + code);
                    } else {
                        resolvedCloses.put(alias.assetId(), new ResolvedClose(alias.assetId(), alias.currencyCode(), normalized.get()));
                    }
                }
                case SUSPENDED -> {
                    if (observation.rawClose() != null) {
                        issues.add("unexpected_price:" + code);
                    } else {
                        suspendedCount++;
                    }
                }
                case NO_TRADE -> {
                    if (observation.rawClose() != null) {
                        issues.add("unexpected_price:" + code);
                    } else {
                        noTradeCount++;
                    }
                }
                case MISSING_CLOSE -> issues.add("missing_close:" + code);
            }
        }

        for (var expectedSymbol : expectedSymbols) {
            if (!seenSymbols.contains(expectedSymbol)) {
                issues.add("missing_expected:" + expectedSymbol);
            }
        }

        if (!issues.isEmpty()) {
            return ImportResult.rejected("cohort_rejected", issues.size(), sample(issues));
        }

        var storedPrices = repository.findStoredPrices(market.id(), tradingDate);
        var conflicts = findStoredPriceConflicts(storedPrices, resolvedCloses, symbolByAssetId);
        var missingCloses = new ArrayList<ResolvedClose>();
        for (var entry : resolvedCloses.entrySet()) {
            if (!storedPrices.containsKey(entry.getKey())) {
                missingCloses.add(entry.getValue());
            }
        }

        boolean hasCompleteSessionBatch = repository.hasCompleteSessionBatch(config.provider(), market.mic(), tradingDate);
        if (hasCompleteSessionBatch) {
            for (var missing : missingCloses) {
                conflicts.add(symbolByAssetId.getOrDefault(missing.assetId(), "asset:" + missing.assetId()));
            }
        }
        if (!conflicts.isEmpty()) {
            return ImportResult.conflict(conflicts.size(), sample(conflicts));
        }
        if (hasCompleteSessionBatch) {
            return ImportResult.unchanged(resolvedCloses.size(), suspendedCount, noTradeCount);
        }

        var retrievedAt = response.retrievedAt() != null
            ? response.retrievedAt().withOffsetSameInstant(ZoneOffset.UTC)
            : OffsetDateTime.ofInstant(receivedAt, ZoneOffset.UTC);
        var metadata = new BatchMetadata(response.source(), response.venue(), response.sourceUrl(), response.sha256(), retrievedAt,
            MAPPING_REVISION);
        long batchId = repository.saveImportedPrices(metadata, tradingDate, missingCloses);
        return ImportResult.accepted(batchId, missingCloses.size(), suspendedCount, noTradeCount);
    }

    static Optional<BigDecimal> normalizePrice(BigDecimal rawClose, BigDecimal multiplier) {
        if (rawClose == null || multiplier == null || rawClose.signum() <= 0 || multiplier.signum() <= 0) {
            return Optional.empty();
        }
        var normalized = rawClose.multiply(multiplier).stripTrailingZeros();
        if (normalized.scale() < 0) {
            normalized = normalized.setScale(0);
        }
        if (normalized.signum() <= 0 || normalized.compareTo(MAX_EXCLUSIVE_PRICE) >= 0 || normalized.scale() > MAX_PRICE_SCALE) {
            return Optional.empty();
        }
        return Optional.of(normalized);
    }

    private static List<String> findStoredPriceConflicts(Map<Long, StoredPrice> storedPrices, Map<Long, ResolvedClose> resolvedCloses,
        Map<Long, String> symbolByAssetId) {
        var conflicts = new ArrayList<String>();
        for (var entry : storedPrices.entrySet()) {
            long assetId = entry.getKey();
            var stored = entry.getValue();
            var incoming = resolvedCloses.get(assetId);
            if (incoming == null || !stored.currencyCode().equals(incoming.currencyCode())
                || stored.closePrice().compareTo(incoming.closePrice()) != 0) {
                conflicts.add(symbolByAssetId.getOrDefault(assetId, "asset:" + assetId));
            }
        }
        return conflicts;
    }

    private static List<String> sample(List<String> values) {
        return values.size() <= SAMPLE_LIMIT ? List.copyOf(values) : List.copyOf(values.subList(0, SAMPLE_LIMIT));
    }

    enum Status {
        ACCEPTED, UNCHANGED, CONFLICT, REJECTED
    }

    record ImportResult(Status status, Long batchId, int pricedCount, int suspendedCount, int noTradeCount, String reason, int issueCount,
        List<String> sampleIssues) {
        static ImportResult accepted(long batchId, int pricedCount, int suspendedCount, int noTradeCount) {
            return new ImportResult(Status.ACCEPTED, batchId, pricedCount, suspendedCount, noTradeCount, null, 0, List.of());
        }

        static ImportResult unchanged(int pricedCount, int suspendedCount, int noTradeCount) {
            return new ImportResult(Status.UNCHANGED, null, pricedCount, suspendedCount, noTradeCount, null, 0, List.of());
        }

        static ImportResult conflict(int conflictCount, List<String> sampleConflicts) {
            return new ImportResult(Status.CONFLICT, null, 0, 0, 0, "price_conflict", conflictCount, sampleConflicts);
        }

        static ImportResult rejected(String reason, int issueCount, List<String> sampleIssues) {
            return new ImportResult(Status.REJECTED, null, 0, 0, 0, reason, issueCount, sampleIssues);
        }
    }
}
