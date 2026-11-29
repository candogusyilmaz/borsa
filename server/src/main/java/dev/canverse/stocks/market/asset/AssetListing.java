package dev.canverse.stocks.market.asset;

import jakarta.validation.constraints.NotNull;
import java.util.List;

public record AssetListing(@NotNull String id, @NotNull String symbol, @NotNull String name, @NotNull List<String> supportedCurrencies) {}
