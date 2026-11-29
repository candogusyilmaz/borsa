package dev.canverse.stocks.investment.position;

import dev.canverse.stocks.investment.portfolio.PortfolioSummary;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
@RequiredArgsConstructor
public class PositionViewRepository {
    private static final Duration MAX_MARK_AGE = Duration.ofDays(7);
    private final JdbcClient jdbc;

    public List<PositionResponse> listOpenPositions(long userId, Long portfolioId) {
        return listOpenPositions(userId, portfolioId == null ? null : List.of(portfolioId), Instant.now());
    }

    public List<PositionResponse> listOpenPositions(long userId, List<Long> portfolioIds, Instant asOf) {
        if (portfolioIds != null && portfolioIds.isEmpty()) {
            return List.of();
        }
        var statement = jdbc.sql("""
            SELECT pos.id, pos.currency_code, pos.quantity, pos.cost_basis,
                   p.id AS portfolio_id, p.name AS portfolio_name, a.id AS asset_id, a.name AS asset_name, a.symbol,
                   q.last AS price, q.daily_change_percent, q.updated_at AS quoted_at
            FROM investment.positions pos
            JOIN investment.portfolios p ON p.id = pos.portfolio_id
            JOIN market.assets a ON a.id = pos.asset_id
            LEFT JOIN market.asset_quotes q ON q.asset_id = a.id AND q.currency_code = pos.currency_code
            WHERE p.user_id = :userId AND p.archived = false AND pos.quantity > 0
            """ + (portfolioIds == null ? "" : " AND p.id IN (:portfolioIds)") + " ORDER BY pos.id").param("userId", userId);
        if (portfolioIds != null) {
            statement.param("portfolioIds", portfolioIds);
        }
        return statement.query((row, index) -> {
            var quotedAt = row.getTimestamp("quoted_at");
            var price = row.getBigDecimal("price");
            var time = quotedAt == null ? null : quotedAt.toInstant();
            var quote = price == null || price.signum() <= 0 || time == null || time.isAfter(asOf)
                ? null
                : new PositionResponse.Quote(price, time, row.getBigDecimal("daily_change_percent"));
            var asset = new PositionResponse.AssetIdentity(row.getString("asset_id"), row.getString("asset_name"), row.getString("symbol"));
            var portfolio = new PortfolioSummary(row.getString("portfolio_id"), row.getString("portfolio_name"));
            var quantity = row.getBigDecimal("quantity");
            var basis = row.getBigDecimal("cost_basis");
            var valuation = PositionValuation.calculate(quantity, basis,
                quote != null && !time.isBefore(asOf.minus(MAX_MARK_AGE)) ? quote.price() : null);
            return new PositionResponse(row.getString("id"), asset, portfolio, row.getString("currency_code"), quantity,
                quantity.stripTrailingZeros().toPlainString(), basis, valuation.averageAcquisitionPrice(), quote, valuation.marketValue(),
                valuation.unrealizedProfit(), valuation.unrealizedReturnPercentage(), null);
        }).list();
    }
}
