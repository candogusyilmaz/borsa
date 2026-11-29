package dev.canverse.stocks.investment.trade;

import com.fasterxml.jackson.annotation.JsonInclude;
import dev.canverse.stocks.investment.portfolio.PortfolioSummary;
import jakarta.validation.constraints.NotNull;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

@JsonInclude(JsonInclude.Include.NON_NULL)
public record TradeResponse(@NotNull String id, @NotNull TradePosition position, @NotNull Trade.Type type, @NotNull BigDecimal quantity,
    @NotNull BigDecimal price, @NotNull BigDecimal grossAmount, BigDecimal realizedProfit, BigDecimal realizedReturnPercentage,
    @NotNull Instant executedAt, @NotNull Instant recordedAt, boolean latestRecorded, @NotNull List<String> tags, String notes) {

    public record TradePosition(@NotNull String id, @NotNull String assetSymbol, @NotNull String assetName, @NotNull String currencyCode,
        @NotNull PortfolioSummary portfolio) {}

}
