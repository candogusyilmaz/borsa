package dev.canverse.stocks.investment.position;

import dev.canverse.stocks.investment.portfolio.PortfolioSummary;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
@RequiredArgsConstructor
public class PositionViewRepository {
    private final JdbcClient jdbc;

    public List<PositionResponse> listOpenPositions(long userId, Long portfolioId) {
        return jdbc.sql("""
            SELECT pos.id, pos.currency_code, pos.quantity, pos.cost_basis, pos.cost_basis / pos.quantity AS average_cost,
                   p.id AS portfolio_id, p.name AS portfolio_name, a.id AS asset_id, a.name AS asset_name, a.symbol,
                   q.last AS price, q.daily_change AS market_change, q.updated_at AS quoted_at
            FROM investment.positions pos
            JOIN investment.portfolios p ON p.id = pos.portfolio_id
            JOIN market.assets a ON a.id = pos.asset_id
            LEFT JOIN market.asset_quotes q ON q.asset_id = a.id AND q.currency_code = pos.currency_code
            WHERE p.user_id = :userId AND p.archived = false AND pos.quantity > 0
              AND (CAST(:portfolioId AS bigint) IS NULL OR p.id = :portfolioId)
            ORDER BY pos.id
            """).param("userId", userId).param("portfolioId", portfolioId).query((row, index) -> {
            var quotedAt = row.getTimestamp("quoted_at");
            var asset = new PositionResponse.QuotedAsset(row.getString("asset_id"), row.getString("asset_name"), row.getString("symbol"),
                row.getBigDecimal("price"), row.getBigDecimal("market_change"), quotedAt == null ? null : quotedAt.toInstant());
            var portfolio = new PortfolioSummary(row.getString("portfolio_id"), row.getString("portfolio_name"));
            return new PositionResponse(row.getString("id"), asset, portfolio, row.getBigDecimal("quantity"),
                row.getBigDecimal("cost_basis"), row.getBigDecimal("average_cost"), row.getString("currency_code"));
        }).list();
    }
}
