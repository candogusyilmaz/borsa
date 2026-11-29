package dev.canverse.stocks.market.provider;

import dev.canverse.stocks.market.quote.MarketQuote;
import dev.canverse.stocks.market.quote.MarketQuoteProvider;
import java.util.List;
import java.util.Objects;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

@Component
@Order(2)
@RequiredArgsConstructor
@ConditionalOnProperty(name = "market-updater.providers.sabah.enabled", havingValue = "true", matchIfMissing = true)
public class SabahBistQuoteProvider implements MarketQuoteProvider {

    private final SabahClient sabahClient;

    @Override
    public String getMarketCode() {
        return "BIST";
    }

    @Override
    public String getName() {
        return "Sabah";
    }

    @Override
    public List<MarketQuote> fetchQuotes() {
        var response = sabahClient.fetchBistStocks();
        if (response == null || response.data() == null || response.data().isEmpty()) {
            return List.of();
        }

        return response.data().stream().map(item -> {
            if (item.symbol() == null || item.price() == null || item.time() == null) {
                return null;
            }
            if (item.price().signum() <= 0) {
                return null;
            }

            var previousClose = item.change() == null ? null : item.price().subtract(item.change());
            if (previousClose != null && previousClose.signum() <= 0) {
                previousClose = null;
            }

            var symbol = item.symbol().trim();
            if (symbol.isEmpty()) {
                return null;
            }

            return new MarketQuote(symbol, symbol, "TRY", item.price(), previousClose, item.time());
        }).filter(Objects::nonNull).toList();
    }
}
