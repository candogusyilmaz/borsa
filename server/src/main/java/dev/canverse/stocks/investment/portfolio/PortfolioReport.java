package dev.canverse.stocks.investment.portfolio;

import dev.canverse.stocks.investment.position.SessionProfit;
import dev.canverse.stocks.investment.trade.RealizedProfitRepository.Amount;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

public record PortfolioReport(@NotNull String id, @NotNull String name, @NotNull List<Valuation> valuations,
    @NotNull List<NativeProfit> profitByCurrency) {

    public record Valuation(@NotNull String currencyCode, @Schema(nullable = true) BigDecimal pricedMarketValue,
        @Schema(nullable = true) BigDecimal remainingCostBasis, @Schema(nullable = true) BigDecimal unrealizedProfit,
        @Schema(nullable = true) BigDecimal unrealizedReturnPercentage, @NotNull int openPositionCount, @NotNull int valuedPositionCount,
        Instant oldestQuoteAt, @Schema(nullable = true) LocalDate fxRateDate, @NotNull List<Weight> allocation) {}

    public record Weight(@NotNull String positionId, @NotNull BigDecimal weightPercentage) {}

    public record NativeProfit(@NotNull String currencyCode, @NotNull Amount lifetimeRealized, @NotNull Amount currentMonthRealized,
        @Schema(nullable = true) BigDecimal lifetimeInvestmentProfit, @Schema(nullable = true) SessionProfit.Summary sessionPnl) {}
}
