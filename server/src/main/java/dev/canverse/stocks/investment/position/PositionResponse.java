package dev.canverse.stocks.investment.position;

import dev.canverse.stocks.investment.portfolio.PortfolioSummary;
import dev.canverse.stocks.market.asset.Asset.AssetType;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import java.math.BigDecimal;
import java.time.Instant;

public record PositionResponse(@NotNull String id, @NotNull AssetIdentity asset, @NotNull PortfolioSummary portfolio,
    @NotNull String currencyCode, @NotNull BigDecimal quantity, @NotNull String availableQuantity, @NotNull BigDecimal remainingCostBasis,
    @NotNull BigDecimal averageAcquisitionPrice, @Schema(nullable = true) Quote quote, @Schema(nullable = true) BigDecimal marketValue,
    @Schema(nullable = true) BigDecimal unrealizedProfit, @Schema(nullable = true) BigDecimal unrealizedReturnPercentage,
    @Schema(nullable = true) SessionProfit.Summary sessionPnl) {

    public record AssetIdentity(@NotNull String id, @NotNull String name, @NotNull String symbol, @NotNull String marketCode,
        @NotNull AssetType type) {}

    public record Quote(@NotNull BigDecimal price, @NotNull Instant observedAt,
        @Schema(nullable = true) BigDecimal marketChangePercentage) {}
}
