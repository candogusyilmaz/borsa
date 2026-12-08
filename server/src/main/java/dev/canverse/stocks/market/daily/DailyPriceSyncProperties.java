package dev.canverse.stocks.market.daily;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import java.net.URI;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.validation.annotation.Validated;

@Validated
@ConfigurationProperties(prefix = "app.market-data.daily-sync")
public record DailyPriceSyncProperties(@DefaultValue("false") boolean enabled,
    @NotNull @DefaultValue("http://127.0.0.1:8081") URI collectorBaseUrl, @NotNull @DefaultValue("3s") Duration connectTimeout,
    @NotNull @DefaultValue("12s") Duration readTimeout, @DefaultValue("false") boolean allowFixtures,
    Map<String, @Valid MarketSyncConfig> markets) {
    public DailyPriceSyncProperties {
        if (connectTimeout != null && (connectTimeout.isZero() || connectTimeout.isNegative())) {
            throw new IllegalArgumentException("connectTimeout must be positive");
        }
        if (readTimeout != null && (readTimeout.isZero() || readTimeout.isNegative())) {
            throw new IllegalArgumentException("readTimeout must be positive");
        }
        markets = markets == null ? Map.of() : Map.copyOf(markets);
    }

    public Optional<MarketSyncConfig> market(String marketCode) {
        if (marketCode == null || marketCode.isBlank()) {
            return Optional.empty();
        }
        var lower = marketCode.toLowerCase(Locale.ROOT);
        var config = markets.get(lower);
        if (config != null) {
            return Optional.of(config);
        }
        return Optional.ofNullable(markets.get(marketCode.toUpperCase(Locale.ROOT)));
    }

    public record MarketSyncConfig(@DefaultValue("false") boolean enabled, String cron,
        @NotNull @DefaultValue("18:30") LocalTime availableAfter, @NotBlank String provider, String collectorPath,
        @NotEmpty List<@NotBlank String> assetTypes, @NotNull LocalDate startDate, @Min(1) @DefaultValue("10") int maxSessionsPerRun) {
        public MarketSyncConfig {
            assetTypes = assetTypes == null ? List.of() : List.copyOf(assetTypes);
        }

        public String resolvedCollectorPath(String marketCode) {
            if (collectorPath != null && !collectorPath.isBlank()) {
                return collectorPath;
            }
            return marketCode.toLowerCase(Locale.ROOT);
        }
    }
}
