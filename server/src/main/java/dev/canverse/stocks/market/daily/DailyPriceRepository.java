package dev.canverse.stocks.market.daily;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
@RequiredArgsConstructor
class DailyPriceRepository {

    private final JdbcClient jdbc;
    private final JdbcTemplate batches;

    Optional<MarketInfo> findMarket(String marketCode) {
        return jdbc.sql("""
            SELECT id, code, mic, timezone, is_active
            FROM market.markets
            WHERE code = :code
            """)
            .param("code", marketCode)
            .query((rs, rowNum) -> new MarketInfo(rs.getLong("id"), rs.getString("code"), rs.getString("mic"), rs.getString("timezone"),
                rs.getBoolean("is_active")))
            .optional();
    }

    Optional<MarketSession> findSession(long marketId, LocalDate tradingDate) {
        return jdbc.sql("""
            SELECT trading_date, is_open, opens_at, closes_at
            FROM market.market_sessions
            WHERE market_id = :marketId
              AND trading_date = :tradingDate
            """).param("marketId", marketId).param("tradingDate", tradingDate).query((rs, rowNum) -> {
            var opensAt = rs.getObject("opens_at", OffsetDateTime.class);
            var closesAt = rs.getObject("closes_at", OffsetDateTime.class);
            return new MarketSession(rs.getObject("trading_date", LocalDate.class), rs.getBoolean("is_open"),
                opensAt == null ? null : opensAt.toInstant(), closesAt == null ? null : closesAt.toInstant());
        }).optional();
    }

    List<LocalDate> findMissingOpenSessions(long marketId, String provider, String venue, LocalDate startDate, LocalDate localToday,
        LocalDate latestDateOnlyEligible, Instant now, int limit) {
        return jdbc.sql("""
            SELECT s.trading_date
            FROM market.market_sessions s
            WHERE s.market_id = :marketId
              AND s.is_open
              AND s.trading_date >= :startDate
              AND (
                  (s.closes_at IS NOT NULL AND s.closes_at <= :now AND s.trading_date <= :localToday)
                  OR (s.closes_at IS NULL AND s.trading_date <= :latestDateOnlyEligible)
              )
              AND NOT EXISTS (
                  SELECT 1
                  FROM market.data_import_batches b
                  WHERE b.dataset = 'DAILY_CLOSE'
                    AND b.source = :provider
                    AND b.source_scope = :venue
                    AND b.correction_ref IS NULL
                    AND b.first_date = s.trading_date
                    AND b.last_date = s.trading_date
              )
            ORDER BY s.trading_date DESC
            LIMIT :limit
            """)
            .param("marketId", marketId)
            .param("provider", provider)
            .param("venue", venue)
            .param("startDate", startDate)
            .param("localToday", localToday)
            .param("latestDateOnlyEligible", latestDateOnlyEligible)
            .param("now", OffsetDateTime.ofInstant(now, ZoneOffset.UTC))
            .param("limit", limit)
            .query(LocalDate.class)
            .list();
    }

    void lockMarketDataImport() {
        // Matches the reviewed market-data importer advisory lock key.
        batches.execute("SELECT pg_advisory_xact_lock(280416, 1)");
    }

    List<AssetAlias> findValidAliases(String provider, String venue, long marketId, LocalDate tradingDate) {
        return jdbc.sql("""
            SELECT p.provider_symbol, p.asset_id, p.currency_code, p.price_multiplier,
                   a.type::text AS asset_type, a.listed_from, a.listed_until
            FROM market.asset_provider_symbols p
            JOIN market.assets a ON a.id = p.asset_id
            WHERE p.provider = :provider
              AND p.provider_venue = :venue
              AND a.market_id = :marketId
              AND p.valid_from <= :tradingDate
              AND (p.valid_to IS NULL OR p.valid_to > :tradingDate)
            ORDER BY p.provider_symbol
            """)
            .param("provider", provider)
            .param("venue", venue)
            .param("marketId", marketId)
            .param("tradingDate", tradingDate)
            .query((rs, rowNum) -> new AssetAlias(rs.getString("provider_symbol"), rs.getLong("asset_id"), rs.getString("currency_code"),
                rs.getBigDecimal("price_multiplier"), rs.getString("asset_type"), rs.getObject("listed_from", LocalDate.class),
                rs.getObject("listed_until", LocalDate.class)))
            .list();
    }

    List<String> findListedAssetsWithoutAlias(long marketId, String provider, String venue, LocalDate tradingDate,
        Collection<String> assetTypes) {
        if (assetTypes.isEmpty()) {
            return List.of();
        }
        return jdbc.sql("""
            SELECT a.symbol
            FROM market.assets a
            WHERE a.market_id = :marketId
              AND a.quote_currency_code IS NOT NULL
              AND a.type::text IN (:assetTypes)
              AND (a.listed_from IS NULL OR a.listed_from <= :tradingDate)
              AND (
                  (a.listed_until IS NOT NULL AND a.listed_until > :tradingDate)
                  OR (a.listed_until IS NULL AND a.is_active)
              )
              AND NOT EXISTS (
                  SELECT 1
                  FROM market.asset_provider_symbols p
                  WHERE p.asset_id = a.id
                    AND p.provider = :provider
                    AND p.provider_venue = :venue
                    AND p.valid_from <= :tradingDate
                    AND (p.valid_to IS NULL OR p.valid_to > :tradingDate)
              )
            ORDER BY a.symbol
            """)
            .param("marketId", marketId)
            .param("provider", provider)
            .param("venue", venue)
            .param("tradingDate", tradingDate)
            .param("assetTypes", assetTypes)
            .query(String.class)
            .list();
    }

    Map<Long, StoredPrice> findStoredPrices(long marketId, LocalDate tradingDate) {
        return jdbc.sql("""
            SELECT p.asset_id, p.currency_code, p.close_price
            FROM market.asset_daily_prices p
            JOIN market.assets a ON a.id = p.asset_id
            WHERE a.market_id = :marketId
              AND p.trading_date = :tradingDate
            """).param("marketId", marketId).param("tradingDate", tradingDate).query(rs -> {
            var prices = new HashMap<Long, StoredPrice>();
            while (rs.next()) {
                prices.put(rs.getLong("asset_id"), new StoredPrice(rs.getString("currency_code"), rs.getBigDecimal("close_price")));
            }
            return prices;
        });
    }

    boolean hasCompleteSessionBatch(String provider, String venue, LocalDate tradingDate) {
        return Boolean.TRUE.equals(jdbc.sql("""
            SELECT EXISTS (
                SELECT 1
                FROM market.data_import_batches
                WHERE dataset = 'DAILY_CLOSE'
                  AND source = :provider
                  AND source_scope = :venue
                  AND correction_ref IS NULL
                  AND first_date = :tradingDate
                  AND last_date = :tradingDate
            )
            """).param("provider", provider).param("venue", venue).param("tradingDate", tradingDate).query(Boolean.class).single());
    }

    long saveImportedPrices(BatchMetadata metadata, LocalDate tradingDate, List<ResolvedClose> closes) {
        long batchId = jdbc.sql("""
            INSERT INTO market.data_import_batches
                (dataset, source, source_scope, source_ref, source_sha256, retrieved_at, first_date, last_date, mapping_revision)
            VALUES ('DAILY_CLOSE', :source, :scope, :sourceRef, :sha256, :retrievedAt, :tradingDate, :tradingDate, :mappingRevision)
            RETURNING id
            """)
            .param("source", metadata.source())
            .param("scope", metadata.venue())
            .param("sourceRef", metadata.sourceRef())
            .param("sha256", metadata.sha256())
            .param("retrievedAt", metadata.retrievedAt())
            .param("tradingDate", tradingDate)
            .param("mappingRevision", metadata.mappingRevision())
            .query(Long.class)
            .single();

        if (!closes.isEmpty()) {
            batches.batchUpdate(
                "INSERT INTO market.asset_daily_prices (asset_id, trading_date, currency_code, close_price, import_batch_id) VALUES (?, ?, ?, ?, ?)",
                closes.stream()
                    .map(close -> new Object[]{close.assetId(), tradingDate, close.currencyCode(), close.closePrice(), batchId})
                    .toList());
        }
        return batchId;
    }

    record MarketInfo(long id, String code, String mic, String timezone, boolean active) {
        ZoneId zoneId() {
            return ZoneId.of(timezone);
        }
    }

    record MarketSession(LocalDate tradingDate, boolean open, Instant opensAt, Instant closesAt) {
        boolean isEligibleAt(Instant now, ZoneId zone, LocalTime availableAfter) {
            if (!open) {
                return false;
            }
            var marketNow = now.atZone(zone);
            var localToday = marketNow.toLocalDate();
            if (closesAt != null) {
                return !closesAt.isAfter(now) && !tradingDate.isAfter(localToday);
            }
            var latestDateOnlyEligible = marketNow.toLocalTime().isBefore(availableAfter) ? localToday.minusDays(1) : localToday;
            return !tradingDate.isAfter(latestDateOnlyEligible);
        }
    }

    record AssetAlias(String providerSymbol, long assetId, String currencyCode, BigDecimal priceMultiplier, String assetType,
        LocalDate listedFrom, LocalDate listedUntil) {
        boolean isWithinListingDates(LocalDate tradingDate) {
            return (listedFrom == null || !listedFrom.isAfter(tradingDate)) && (listedUntil == null || listedUntil.isAfter(tradingDate));
        }
    }

    record StoredPrice(String currencyCode, BigDecimal closePrice) {}

    record ResolvedClose(long assetId, String currencyCode, BigDecimal closePrice) {}

    record BatchMetadata(String source, String venue, String sourceRef, String sha256, OffsetDateTime retrievedAt,
        String mappingRevision) {}
}
