package dev.canverse.stocks.investment.trade;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

public record RealizedProfitSeries(@NotNull String currencyCode, @NotNull String zone, @NotNull LocalDate from, @NotNull LocalDate to,
    LocalDate previousAnchor, LocalDate nextAnchor, @NotNull RealizedProfitRepository.Amount total, @NotNull List<Point> points) {

    public enum Range {
        WEEK, YEAR, THREE_MONTHS, SIX_MONTHS, ALL
    }

    public enum Grouping {
        DAY, WEEK, MONTH
    }

    public record Point(@NotNull LocalDate startDate, @Schema(nullable = true) BigDecimal profit,
        @Schema(nullable = true) BigDecimal cumulativeProfit, @NotNull long saleCount, @NotNull long coveredSaleCount) {}

}
