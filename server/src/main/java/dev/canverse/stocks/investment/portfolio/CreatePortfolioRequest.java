package dev.canverse.stocks.investment.portfolio;

import jakarta.validation.constraints.NotBlank;

public record CreatePortfolioRequest(@NotBlank String name) {}
