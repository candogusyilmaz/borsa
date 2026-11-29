package dev.canverse.stocks.currency;

import jakarta.validation.constraints.NotNull;

public record SelectItem(@NotNull String value, @NotNull String label) {}
