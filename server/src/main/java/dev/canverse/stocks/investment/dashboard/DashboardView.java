package dev.canverse.stocks.investment.dashboard;

import jakarta.validation.constraints.NotNull;

public record DashboardView(@NotNull String id, @NotNull String name, @NotNull String reportingCurrency, @NotNull boolean isDefault,
    @NotNull MonthlyRealizedProfit monthlyRealizedProfit, @NotNull PortfolioValuation valuation) {}
