package dev.canverse.stocks.investment.trade;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.PositiveOrZero;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

public record CreateTradeRequest(@NotNull Trade.Type type, @NotNull Long assetId, @NotNull String currencyCode,
    @NotNull @Positive BigDecimal quantity, @NotNull @Positive BigDecimal price, @PositiveOrZero BigDecimal commission,
    @NotNull Instant executedAt, String notes, List<String> tags) {}
