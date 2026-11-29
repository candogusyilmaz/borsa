package dev.canverse.stocks.investment.position;

import dev.canverse.stocks.investment.position.SessionProfit.Window;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
@RequiredArgsConstructor
public class SessionProfitRepository {
    private final JdbcClient jdbc;

    /**
     * Marks supplied by the caller must belong to this verified market session and currency. The latest quote table alone
     * cannot establish that relationship.
     */
    public Map<String, SessionProfit> read(long userId, List<Long> portfolioIds, String currency, Window window, Map<String, Marks> marks) {
        var results = new LinkedHashMap<String, SessionProfit>();
        if (portfolioIds.isEmpty()) {
            return results;
        }
        jdbc.sql("""
            WITH exposure AS (
                SELECT pos.id, pos.asset_id, pos.quantity AS materialized_quantity,
                       coalesce(sum(CASE WHEN t.type = 'BUY' THEN t.quantity ELSE -t.quantity END), 0) AS replay_quantity,
                       coalesce(sum(CASE WHEN t.type = 'BUY' THEN t.quantity ELSE -t.quantity END)
                           FILTER (WHERE t.executed_at <= :opening), 0) AS opening_quantity,
                       coalesce(sum(CASE WHEN t.type = 'BUY' THEN t.quantity ELSE -t.quantity END)
                           FILTER (WHERE t.executed_at <= :ending), 0) AS ending_quantity,
                       coalesce(sum(round(t.quantity*t.price, 18))
                           FILTER (WHERE t.type = 'BUY' AND t.executed_at > :opening AND t.executed_at <= :ending), 0) AS purchases,
                       coalesce(sum(round(t.quantity*t.price, 18))
                           FILTER (WHERE t.type = 'SELL' AND t.executed_at > :opening AND t.executed_at <= :ending), 0) AS proceeds,
                       max(t.executed_at) FILTER (WHERE t.executed_at > :opening AND t.executed_at <= :ending) AS last_execution,
                       count(*) FILTER (WHERE t.executed_at > :opening AND t.executed_at <= :ending AND t.commission <> 0) AS unsupported
                FROM investment.positions pos
                JOIN investment.portfolios p ON p.id = pos.portfolio_id
                JOIN market.assets asset ON asset.id = pos.asset_id
                JOIN market.markets m ON m.id = asset.market_id
                LEFT JOIN investment.trades t ON t.position_id = pos.id
                WHERE p.user_id = :userId AND NOT p.archived AND p.id IN (:portfolioIds)
                  AND pos.currency_code = :currency AND m.code = :market
                GROUP BY pos.id, pos.asset_id, pos.quantity
            )
            SELECT * FROM exposure
            WHERE opening_quantity <> 0 OR ending_quantity <> 0 OR last_execution IS NOT NULL OR replay_quantity <> materialized_quantity
            ORDER BY id
            """)
            .param("userId", userId)
            .param("portfolioIds", portfolioIds)
            .param("currency", currency)
            .param("market", window.marketCode())
            .param("opening", window.startExclusive().atOffset(ZoneOffset.UTC))
            .param("ending", window.endInclusive().atOffset(ZoneOffset.UTC))
            .query((row, index) -> {
                var lastExecution = row.getObject("last_execution", OffsetDateTime.class);
                var input = marks.get(row.getString("asset_id"));
                var initialQuantity = row.getBigDecimal("opening_quantity");
                var endingQuantity = row.getBigDecimal("ending_quantity");
                var result = row.getLong("unsupported") == 0 && initialQuantity.signum() >= 0 && endingQuantity.signum() >= 0
                    && row.getBigDecimal("replay_quantity").compareTo(row.getBigDecimal("materialized_quantity")) == 0
                        ? SessionProfit.calculate(initialQuantity, input == null ? null : input.openingPrice(), endingQuantity,
                            endPrice(input, window, lastExecution), row.getBigDecimal("purchases"), row.getBigDecimal("proceeds"))
                        : null;
                return new PositionResult(row.getString("id"), result);
            })
            .list()
            .forEach(result -> results.put(result.positionId(), result.profit()));
        return results;
    }

    private static BigDecimal endPrice(Marks marks, Window window, OffsetDateTime lastExecution) {
        if (marks == null || marks.endingObservedAt() == null) {
            return null;
        }
        var observedAt = marks.endingObservedAt();
        if (!observedAt.isAfter(window.startExclusive()) || observedAt.isAfter(window.endInclusive())
            || lastExecution != null && observedAt.isBefore(lastExecution.toInstant())) {
            return null;
        }
        return marks.endingPrice();
    }

    public record Marks(BigDecimal openingPrice, BigDecimal endingPrice, Instant endingObservedAt) {}

    private record PositionResult(String positionId, SessionProfit profit) {}
}
