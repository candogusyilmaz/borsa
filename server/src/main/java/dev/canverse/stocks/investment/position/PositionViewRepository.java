package dev.canverse.stocks.investment.position;

import dev.canverse.stocks.investment.portfolio.PortfolioSummary;
import dev.canverse.stocks.market.asset.Asset.AssetType;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
@RequiredArgsConstructor
public class PositionViewRepository {
    private final JdbcClient jdbc;

    List<SessionPosition> findForSession(long userId, List<Long> portfolioIds, String currency, String market) {
        if (portfolioIds.isEmpty()) {
            return List.of();
        }
        return jdbc.sql("""
            SELECT pos.id, pos.asset_id, pos.quantity, pos.cost_basis
            FROM investment.positions pos
            JOIN investment.portfolios p ON p.id = pos.portfolio_id
            JOIN market.assets a ON a.id = pos.asset_id
            JOIN market.markets m ON m.id = a.market_id
            WHERE p.user_id = :userId AND NOT p.archived AND p.id IN (:portfolios)
              AND pos.currency_code = :currency AND m.code = :market
            ORDER BY pos.id
            """)
            .param("userId", userId)
            .param("portfolios", portfolioIds)
            .param("currency", currency)
            .param("market", market)
            .query((row, index) -> new SessionPosition(row.getLong("id"), row.getLong("asset_id"), row.getBigDecimal("quantity"),
                row.getBigDecimal("cost_basis")))
            .list();
    }

    public List<PositionRow> findCandidates(long userId, List<Long> portfolioIds) {
        if (portfolioIds != null && portfolioIds.isEmpty()) {
            return List.of();
        }
        var statement = jdbc.sql("""
            SELECT pos.id, pos.currency_code, pos.quantity, pos.cost_basis,
                   p.id AS portfolio_id, p.name AS portfolio_name, a.id AS asset_id, a.name AS asset_name, a.symbol, a.type,
                   m.code AS market_code, m.timezone,
                   q.last AS price, q.daily_change_percent, q.updated_at AS quoted_at, q.observed_at, q.session_date,
                   q.observation_kind, q.observation_source
            FROM investment.positions pos
            JOIN investment.portfolios p ON p.id = pos.portfolio_id
            JOIN market.assets a ON a.id = pos.asset_id
            JOIN market.markets m ON m.id = a.market_id
            LEFT JOIN market.asset_quotes q ON q.asset_id = a.id AND q.currency_code = pos.currency_code
            WHERE p.user_id = :userId AND NOT p.archived
              AND (pos.quantity > 0 OR pos.cost_basis <> 0 OR EXISTS (
                  SELECT 1 FROM market.asset_actions action WHERE action.asset_id = a.id))
            """ + (portfolioIds == null ? "" : " AND p.id IN (:portfolioIds)") + " ORDER BY pos.id").param("userId", userId);
        if (portfolioIds != null) {
            statement.param("portfolioIds", portfolioIds);
        }
        return statement.query((row, index) -> {
            // Legacy ingestion writes a JDBC Timestamp into this timestamp-without-time-zone column.
            var updated = row.getTimestamp("quoted_at");
            var observed = row.getObject("observed_at", OffsetDateTime.class);
            var asset = new PositionResponse.AssetIdentity(row.getString("asset_id"), row.getString("asset_name"), row.getString("symbol"),
                row.getString("market_code"), AssetType.valueOf(row.getString("type")));
            var portfolio = new PortfolioSummary(row.getString("portfolio_id"), row.getString("portfolio_name"));
            var price = row.getBigDecimal("price");
            var mark = price == null
                ? null
                : new QuoteRow(price, row.getBigDecimal("daily_change_percent"), updated == null ? null : updated.toInstant(),
                    observed == null ? null : observed.toInstant(), row.getObject("session_date", LocalDate.class),
                    row.getString("observation_kind"), row.getString("observation_source"));
            return new PositionRow(row.getLong("id"), row.getLong("asset_id"), asset, portfolio, row.getString("timezone"),
                row.getString("currency_code"), row.getBigDecimal("quantity"), row.getBigDecimal("cost_basis"), mark);
        }).list();
    }

    public record PositionRow(long id, long assetId, PositionResponse.AssetIdentity asset, PortfolioSummary portfolio, String timezone,
        String currency, BigDecimal quantity, BigDecimal basis, QuoteRow quote) {}

    public record QuoteRow(BigDecimal price, BigDecimal dailyChangePercent, Instant quotedAt, Instant observedAt, LocalDate sessionDate,
        String kind, String source) {}

    record SessionPosition(long id, long assetId, BigDecimal quantity, BigDecimal basis) {}
}
