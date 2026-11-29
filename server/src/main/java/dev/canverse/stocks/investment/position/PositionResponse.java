package dev.canverse.stocks.investment.position;

import com.fasterxml.jackson.annotation.JsonInclude;
import dev.canverse.stocks.investment.portfolio.PortfolioSummary;
import jakarta.validation.constraints.NotNull;
import java.math.BigDecimal;
import java.time.Instant;

@JsonInclude(JsonInclude.Include.NON_NULL)
public record PositionResponse(@NotNull String id, @NotNull QuotedAsset asset, @NotNull PortfolioSummary portfolio,
    @NotNull BigDecimal quantity, @NotNull BigDecimal costBasis, @NotNull BigDecimal averageCost, @NotNull String currencyCode) {

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record QuotedAsset(@NotNull String id, @NotNull String name, @NotNull String symbol, BigDecimal price, BigDecimal marketChange,
        Instant quotedAt) {}

}
