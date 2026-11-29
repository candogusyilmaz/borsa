package dev.canverse.stocks.investment.trade;

import dev.canverse.stocks.investment.portfolio.PortfolioSummary;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.OffsetDateTime;
import java.util.Arrays;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
@RequiredArgsConstructor
public class TradeViewRepository {
    private static final String SELECT_TRADES = """
        SELECT t.id, t.type, t.quantity, t.price, round(t.price * t.quantity, 18) AS gross_amount, t.executed_at, t.recorded_at,
               t.realized_profit, t.realized_return_percentage, t.metadata ->> 'notes' AS notes,
               ARRAY(SELECT jsonb_array_elements_text(CASE WHEN jsonb_typeof(t.metadata -> 'tags') = 'array'
                     THEN t.metadata -> 'tags' ELSE '[]'::jsonb END)) AS tags,
               pos.id AS position_id, pos.currency_code, a.symbol AS asset_symbol, a.name AS asset_name,
               p.id AS portfolio_id, p.name AS portfolio_name,
               NOT EXISTS (SELECT 1 FROM investment.trades later WHERE later.position_id = t.position_id AND later.id > t.id)
                   AS latest_recorded
        FROM investment.trades t
        JOIN investment.positions pos ON pos.id = t.position_id
        JOIN investment.portfolios p ON p.id = pos.portfolio_id
        JOIN market.assets a ON a.id = pos.asset_id
        """;
    private final JdbcClient jdbc;

    public List<TradeResponse> listTrades(long userId, Long portfolioId) {
        return jdbc.sql(SELECT_TRADES + """
            WHERE p.user_id = :userId AND p.archived = false
              AND (CAST(:portfolioId AS bigint) IS NULL OR p.id = :portfolioId)
            ORDER BY t.executed_at DESC, t.id DESC
            """).param("userId", userId).param("portfolioId", portfolioId).query(TradeViewRepository::mapTrade).list();
    }

    public List<TradeResponse> listActiveTrades(long userId, long positionId) {
        return jdbc.sql("""
            WITH last_close AS (
                SELECT executed_at, id
                FROM investment.trades
                WHERE position_id = :positionId AND post_trade_quantity = 0
                ORDER BY executed_at DESC, id DESC
                LIMIT 1
            )
            """ + SELECT_TRADES + """
            LEFT JOIN last_close c ON true
            WHERE p.user_id = :userId AND p.archived = false AND pos.id = :positionId
              AND (c.id IS NULL OR (t.executed_at, t.id) > (c.executed_at, c.id))
            ORDER BY t.executed_at DESC, t.id DESC
            """).param("userId", userId).param("positionId", positionId).query(TradeViewRepository::mapTrade).list();
    }

    private static TradeResponse mapTrade(ResultSet row, int index) throws SQLException {
        var portfolio = new PortfolioSummary(row.getString("portfolio_id"), row.getString("portfolio_name"));
        var position = new TradeResponse.TradePosition(row.getString("position_id"), row.getString("asset_symbol"),
            row.getString("asset_name"), row.getString("currency_code"), portfolio);
        return new TradeResponse(row.getString("id"), position, Trade.Type.valueOf(row.getString("type")), row.getBigDecimal("quantity"),
            row.getBigDecimal("price"), row.getBigDecimal("gross_amount"), row.getBigDecimal("realized_profit"),
            row.getBigDecimal("realized_return_percentage"), row.getObject("executed_at", OffsetDateTime.class).toInstant(),
            row.getObject("recorded_at", OffsetDateTime.class).toInstant(), row.getBoolean("latest_recorded"),
            Arrays.asList((String[]) row.getArray("tags").getArray()), row.getString("notes"));
    }
}
