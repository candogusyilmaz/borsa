package dev.canverse.stocks.investment.dashboard;

import dev.canverse.stocks.common.DecimalMath;
import dev.canverse.stocks.investment.trade.Trade;
import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
@RequiredArgsConstructor
public class DashboardValuationRepository {
    private static final String DASHBOARD_PORTFOLIOS = """
        FROM investment.dashboard_portfolios dp
        JOIN investment.portfolios p ON p.id = dp.portfolio_id
        """;
    private static final String ACTIVE_MEMBERSHIP = """
        WHERE dp.dashboard_id = :dashboardId AND p.user_id = :userId AND p.archived = false
        """;
    private final JdbcClient jdbc;

    public MonthlyRealizedProfit calculateMonthlyRealizedProfit(long dashboardId, long userId, String reportingCurrency) {
        return jdbc.sql("""
            SELECT COALESCE(SUM(public.convert_currency(t.realized_profit, pos.currency_code, :currency))
                       FILTER (WHERE date_trunc('month', t.executed_at) = date_trunc('month', CURRENT_DATE)), 0) AS current_profit,
                   COALESCE(SUM(public.convert_currency(t.realized_profit, pos.currency_code, :currency))
                       FILTER (WHERE date_trunc('month', t.executed_at) =
                               date_trunc('month', CURRENT_DATE - INTERVAL '1 month')), 0) AS previous_profit
            """ + DASHBOARD_PORTFOLIOS + """
            JOIN investment.positions pos ON pos.portfolio_id = p.id
            JOIN investment.trades t ON t.position_id = pos.id AND t.realized_profit IS NOT NULL
            """ + ACTIVE_MEMBERSHIP)
            .param("dashboardId", dashboardId)
            .param("userId", userId)
            .param("currency", reportingCurrency)
            .query((row, index) -> {
                var current = row.getBigDecimal("current_profit");
                var previous = row.getBigDecimal("previous_profit");
                return new MonthlyRealizedProfit(current, previous, DecimalMath.percentageChange(current, previous));
            })
            .single();
    }

    public PortfolioValuation calculateMarketValue(long dashboardId, long userId, String reportingCurrency) {
        return jdbc.sql("""
            SELECT SUM(public.convert_currency(pos.cost_basis, pos.currency_code, :currency)) AS cost_basis,
                   SUM(public.convert_currency(q.last, pos.currency_code, :currency) * pos.quantity) AS market_value,
                   EXISTS (SELECT 1
            """ + DASHBOARD_PORTFOLIOS + ACTIVE_MEMBERSHIP + """
                   ) AS has_portfolios
            """ + DASHBOARD_PORTFOLIOS + """
            JOIN investment.positions pos ON pos.portfolio_id = p.id
            JOIN market.asset_quotes q ON q.asset_id = pos.asset_id AND q.currency_code = pos.currency_code
            """ + ACTIVE_MEMBERSHIP)
            .param("dashboardId", dashboardId)
            .param("userId", userId)
            .param("currency", reportingCurrency)
            .query((row, index) -> {
                var hasPortfolios = row.getBoolean("has_portfolios");
                var costBasis = hasPortfolios ? row.getBigDecimal("cost_basis") : BigDecimal.ZERO;
                var marketValue = hasPortfolios ? row.getBigDecimal("market_value") : BigDecimal.ZERO;
                return new PortfolioValuation(marketValue, costBasis, DecimalMath.percentageChange(marketValue, costBasis));
            })
            .single();
    }

    // Preserve the chart's existing rounding on each converted trade.
    public List<DashboardTrade> listTrades(long dashboardId, long userId, String reportingCurrency) {
        return jdbc.sql("""
            SELECT t.id, t.type, t.executed_at, t.quantity, t.price, a.symbol, p.id AS portfolio_id, pos.id AS position_id,
                   round(public.convert_currency(t.realized_profit, pos.currency_code, :currency), 2) AS realized_profit
            """ + DASHBOARD_PORTFOLIOS + """
            JOIN investment.positions pos ON pos.portfolio_id = p.id
            JOIN investment.trades t ON t.position_id = pos.id
            JOIN market.assets a ON a.id = pos.asset_id
            """ + ACTIVE_MEMBERSHIP + """
            ORDER BY t.executed_at DESC, t.id DESC
            """)
            .param("dashboardId", dashboardId)
            .param("userId", userId)
            .param("currency", reportingCurrency)
            .query((row, index) -> new DashboardTrade(row.getString("id"), Trade.Type.valueOf(row.getString("type")),
                row.getString("portfolio_id"), row.getString("position_id"), row.getString("symbol"), row.getBigDecimal("price"),
                row.getBigDecimal("quantity"), row.getBigDecimal("realized_profit"),
                row.getObject("executed_at", OffsetDateTime.class).toInstant()))
            .list();
    }
}
