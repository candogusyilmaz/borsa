package dev.canverse.stocks.investment.dashboard;

import dev.canverse.stocks.investment.portfolio.PortfolioReport.NativeProfit;
import dev.canverse.stocks.investment.portfolio.PortfolioReport.Valuation;
import dev.canverse.stocks.investment.position.PositionResponse;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import java.math.BigDecimal;
import java.util.List;

public record DashboardView(@NotNull String id, @NotNull String name, @NotNull String reportingCurrency, boolean isDefault,
    @NotNull Valuation valuation, @NotNull List<LinkedPortfolio> linkedPortfolios, @NotNull List<TopPosition> topPositions,
    @NotNull List<NativeProfit> profitByCurrency, @NotNull SalesSummary sales) {

    public record LinkedPortfolio(@NotNull String id, @NotNull String name, @NotNull Valuation valuation, BigDecimal weightPercentage) {}

    public record TopPosition(@NotNull PositionResponse position, @NotNull BigDecimal marketValue) {}

    public record SalesSummary(@NotNull long saleCount, @NotNull long coveredSaleCount, @NotNull long profitableSaleCount,
        @Schema(nullable = true) BigDecimal winRatePercentage) {}
}
