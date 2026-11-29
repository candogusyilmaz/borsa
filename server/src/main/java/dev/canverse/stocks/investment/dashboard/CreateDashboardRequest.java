package dev.canverse.stocks.investment.dashboard;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import java.util.List;

public record CreateDashboardRequest(@NotBlank String name, @NotBlank String currencyId, @NotNull List<@NotBlank String> portfolioIds) {}
