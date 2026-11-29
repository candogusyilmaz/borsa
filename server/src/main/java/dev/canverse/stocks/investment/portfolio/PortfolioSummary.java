package dev.canverse.stocks.investment.portfolio;

import jakarta.validation.constraints.NotNull;

public record PortfolioSummary(@NotNull String id, @NotNull String name) {}
