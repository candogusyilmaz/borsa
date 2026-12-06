package dev.canverse.stocks.market.asset;

import dev.canverse.stocks.market.asset.Asset.AssetType;
import jakarta.validation.constraints.NotNull;

public record AssetListing(@NotNull String id, @NotNull String symbol, @NotNull String name, @NotNull String marketCode,
    @NotNull AssetType type, @NotNull String quoteCurrencyCode) {}
