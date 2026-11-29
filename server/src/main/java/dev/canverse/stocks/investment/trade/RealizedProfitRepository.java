package dev.canverse.stocks.investment.trade;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
@RequiredArgsConstructor
public class RealizedProfitRepository {
    private static final String OWNED_SALES = """
        FROM investment.trades t
        JOIN investment.positions pos ON pos.id = t.position_id
        JOIN investment.portfolios p ON p.id = pos.portfolio_id
        WHERE p.user_id = :userId AND NOT p.archived AND p.id IN (:portfolioIds) AND t.type = 'SELL'
        """;

    private final JdbcClient jdbc;

    public List<CurrencyTotals> totals(long userId, List<Long> portfolioIds, OffsetDateTime monthStart, OffsetDateTime nextMonth) {
        if (portfolioIds.isEmpty()) {
            return List.of();
        }
        return jdbc.sql("""
            SELECT pos.currency_code, sum(t.realized_profit) AS profit, count(*) AS sales, count(t.realized_profit) AS covered,
                   count(*) FILTER (WHERE t.realized_profit > 0) AS profitable,
                   sum(t.realized_profit) FILTER (WHERE t.executed_at >= :monthStart AND t.executed_at < :nextMonth) AS month_profit,
                   count(*) FILTER (WHERE t.executed_at >= :monthStart AND t.executed_at < :nextMonth) AS month_sales,
                   count(t.realized_profit) FILTER (WHERE t.executed_at >= :monthStart AND t.executed_at < :nextMonth) AS month_covered
            """ + OWNED_SALES + " GROUP BY pos.currency_code")
            .param("userId", userId)
            .param("portfolioIds", portfolioIds)
            .param("monthStart", monthStart)
            .param("nextMonth", nextMonth)
            .query((row, index) -> new CurrencyTotals(row.getString("currency_code"),
                Amount.of(row.getBigDecimal("profit"), row.getLong("sales"), row.getLong("covered")),
                Amount.of(row.getBigDecimal("month_profit"), row.getLong("month_sales"), row.getLong("month_covered")),
                row.getLong("profitable")))
            .list();
    }

    public LocalDate firstSaleDate(long userId, List<Long> portfolioIds, String currency, ZoneId zone) {
        if (portfolioIds.isEmpty()) {
            return null;
        }
        return jdbc
            .sql("SELECT cast(min(t.executed_at) AT TIME ZONE :zone AS date) AS first_sale " + OWNED_SALES
                + " AND pos.currency_code = :currency")
            .param("userId", userId)
            .param("portfolioIds", portfolioIds)
            .param("zone", zone.getId())
            .param("currency", currency)
            .query((row, index) -> row.getObject("first_sale", LocalDate.class))
            .optional()
            .orElse(null);
    }

    public List<Bucket> buckets(long userId, List<Long> portfolioIds, String currency, ZoneId zone, String bucket, OffsetDateTime start,
        OffsetDateTime end) {
        if (portfolioIds.isEmpty()) {
            return List.of();
        }
        return jdbc.sql("""
            SELECT cast(date_trunc(:bucket, t.executed_at AT TIME ZONE :zone) AS date) AS start_date,
                   sum(t.realized_profit) AS profit, count(*) AS sales, count(t.realized_profit) AS covered
            """ + OWNED_SALES + """
              AND pos.currency_code = :currency AND t.executed_at >= :start AND t.executed_at < :end
            GROUP BY start_date ORDER BY start_date
            """)
            .param("userId", userId)
            .param("portfolioIds", portfolioIds)
            .param("currency", currency)
            .param("bucket", bucket)
            .param("zone", zone.getId())
            .param("start", start)
            .param("end", end)
            .query((row, index) -> new Bucket(row.getObject("start_date", LocalDate.class),
                Amount.of(row.getBigDecimal("profit"), row.getLong("sales"), row.getLong("covered"))))
            .list();
    }

    public record CurrencyTotals(String currencyCode, Amount lifetime, Amount currentMonth, long profitableSaleCount) {}

    public record Bucket(LocalDate startDate, Amount amount) {}

    public record Amount(@Schema(nullable = true) BigDecimal profit, @NotNull long saleCount, @NotNull long coveredSaleCount) {
        public static final Amount EMPTY = new Amount(BigDecimal.ZERO, 0, 0);

        static Amount of(BigDecimal profit, long saleCount, long coveredSaleCount) {
            if (saleCount == 0) {
                return EMPTY;
            }
            return new Amount(saleCount == coveredSaleCount ? profit : null, saleCount, coveredSaleCount);
        }
    }
}
