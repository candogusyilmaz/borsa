package dev.canverse.stocks.investment.valuation;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

public record HistoricalValuationSeries(@NotNull String currencyCode, @NotNull LocalDate from, @NotNull LocalDate to,
    @NotNull List<ValuationPoint> points) {
    public record ValuationPoint(@NotNull LocalDate date, @Schema(nullable = true) BigDecimal marketValue,
        @Schema(nullable = true) BigDecimal pricedMarketValue, @NotNull int positionsInScope, @NotNull int positionsValued,
        @Schema(nullable = true) LocalDate oldestPriceDate, @Schema(nullable = true) LocalDate fxRateDate,
        @NotNull List<String> missingReasons) {}
}
