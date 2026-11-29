package dev.canverse.stocks.investment.dashboard;

import com.fasterxml.jackson.annotation.JsonInclude;
import dev.canverse.stocks.investment.trade.Trade;
import jakarta.validation.constraints.NotNull;
import java.math.BigDecimal;
import java.time.Instant;

@JsonInclude(JsonInclude.Include.NON_NULL)
public record DashboardTrade(@NotNull String id, @NotNull Trade.Type type, @NotNull String portfolioId, @NotNull String positionId,
    @NotNull String symbol, @NotNull BigDecimal price, @NotNull BigDecimal quantity, BigDecimal realizedProfit,
    @NotNull Instant executedAt) {}
