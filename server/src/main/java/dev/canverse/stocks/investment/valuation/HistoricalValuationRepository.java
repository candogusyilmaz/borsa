package dev.canverse.stocks.investment.valuation;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.support.SqlArrayValue;
import org.springframework.stereotype.Repository;

@Repository
@RequiredArgsConstructor
public class HistoricalValuationRepository {
    private static final String MARKET_SESSIONS = """
        SELECT s.market_id, s.trading_date, s.opens_at, s.closes_at,
               CASE WHEN s.is_open THEN greatest(s.trading_date, coalesce(
                   (s.closes_at AT TIME ZONE 'UTC')::date,
                   (((s.trading_date + 1)::timestamp AT TIME ZONE m.timezone - interval '1 microsecond') AT TIME ZONE 'UTC')::date))
               END AS eligible_day
        FROM market.market_sessions s
        JOIN market.markets m ON m.id = s.market_id
        WHERE s.market_id IN (:marketIds) AND s.trading_date <= :endDate
        ORDER BY s.market_id, s.trading_date
        """;

    static final String RAW_CLOSES_SQL = """
        SELECT p.asset_id, p.currency_code, p.trading_date, p.close_price
        FROM unnest(CAST(:assetIds AS bigint[]), CAST(:currencies AS text[]),
                    CAST(:firstDates AS date[]), CAST(:lastDates AS date[]))
            AS bounds(asset_id, currency_code, first_date, last_date)
        JOIN market.asset_daily_prices p
            ON p.asset_id = bounds.asset_id
           AND p.currency_code = bounds.currency_code
           AND p.trading_date BETWEEN bounds.first_date AND bounds.last_date
        """;

    private final JdbcClient jdbc;

    public List<OwnedPositionRow> findOwnedPositions(long userId, List<Long> portfolioIds) {
        if (portfolioIds.isEmpty()) {
            return List.of();
        }
        return jdbc.sql("""
            SELECT pos.id AS position_id, pos.asset_id,
                   pos.quantity AS materialized_quantity, pos.cost_basis AS materialized_cost_basis,
                   a.quote_currency_code, a.listed_from, a.listed_until, a.market_id, m.timezone,
                   cov.covered_from, cov.covered_until
            FROM investment.positions pos
            JOIN investment.portfolios pf ON pf.id = pos.portfolio_id
            JOIN market.assets a ON a.id = pos.asset_id
            JOIN market.markets m ON m.id = a.market_id
            LEFT JOIN market.asset_action_coverage cov ON cov.asset_id = a.id
            WHERE pf.user_id = :userId AND NOT pf.archived AND pf.id IN (:portfolioIds)
            ORDER BY pos.id
            """)
            .param("userId", userId)
            .param("portfolioIds", portfolioIds)
            .query((rs, index) -> new OwnedPositionRow(rs.getLong("position_id"), rs.getLong("asset_id"),
                rs.getBigDecimal("materialized_quantity"), rs.getBigDecimal("materialized_cost_basis"), rs.getString("quote_currency_code"),
                rs.getObject("listed_from", LocalDate.class), rs.getObject("listed_until", LocalDate.class), rs.getLong("market_id"),
                rs.getString("timezone"), rs.getObject("covered_from", LocalDate.class), rs.getObject("covered_until", LocalDate.class)))
            .list();
    }

    Map<Long, List<Session>> findSessions(List<Long> marketIds, LocalDate to) {
        return jdbc.sql(MARKET_SESSIONS).param("marketIds", marketIds).param("endDate", to).query(rs -> {
            var markets = new HashMap<Long, List<Session>>();
            while (rs.next()) {
                var opensAt = rs.getObject("opens_at", OffsetDateTime.class);
                var closesAt = rs.getObject("closes_at", OffsetDateTime.class);
                markets.computeIfAbsent(rs.getLong("market_id"), ignored -> new ArrayList<>())
                    .add(new Session(rs.getObject("trading_date", LocalDate.class), rs.getObject("eligible_day", LocalDate.class),
                        opensAt == null ? null : opensAt.toInstant(), closesAt == null ? null : closesAt.toInstant()));
            }
            return markets;
        });
    }

    Map<Long, Map<LocalDate, BigDecimal>> findRawCloses(Collection<PriceRange> ranges) {
        if (ranges.isEmpty()) {
            return Map.of();
        }
        // Build all four equal-length arrays from the same bounds in the same order.
        int size = ranges.size();
        var assetIds = new Object[size];
        var currencies = new Object[size];
        var firstDates = new Object[size];
        var lastDates = new Object[size];
        int i = 0;
        for (var range : ranges) {
            assetIds[i] = range.assetId;
            currencies[i] = range.currency;
            firstDates[i] = range.firstDate;
            lastDates[i] = range.lastDate;
            i++;
        }
        return jdbc.sql(RAW_CLOSES_SQL)
            .param("assetIds", new SqlArrayValue("int8", assetIds))
            .param("currencies", new SqlArrayValue("text", currencies))
            .param("firstDates", new SqlArrayValue("date", firstDates))
            .param("lastDates", new SqlArrayValue("date", lastDates))
            .query(rs -> {
                var prices = new HashMap<Long, Map<LocalDate, BigDecimal>>();
                while (rs.next()) {
                    prices.computeIfAbsent(rs.getLong("asset_id"), ignored -> new HashMap<>())
                        .put(rs.getObject("trading_date", LocalDate.class), rs.getBigDecimal("close_price"));
                }
                return prices;
            });
    }

    record Session(LocalDate date, LocalDate eligibleDay, Instant opensAt, Instant closesAt) {}

    static final class PriceRange {
        private final long assetId;
        private final String currency;
        private LocalDate firstDate;
        private LocalDate lastDate;

        PriceRange(long assetId, String currency, LocalDate day) {
            this.assetId = assetId;
            this.currency = currency;
            this.firstDate = day;
            this.lastDate = day;
        }

        void include(LocalDate day) {
            if (day.isBefore(firstDate)) {
                firstDate = day;
            }
            if (day.isAfter(lastDate)) {
                lastDate = day;
            }
        }
    }

    public record OwnedPositionRow(long positionId, long assetId, BigDecimal materializedQuantity, BigDecimal materializedCostBasis,
        String quoteCurrencyCode, LocalDate listedFrom, LocalDate listedUntil, long marketId, String timezone, LocalDate coveredFrom,
        LocalDate coveredUntil) {}

}
