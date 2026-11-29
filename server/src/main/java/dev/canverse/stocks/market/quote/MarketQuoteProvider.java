package dev.canverse.stocks.market.quote;

import java.util.List;

public interface MarketQuoteProvider {
    String getMarketCode();

    String getName();

    List<MarketQuote> fetchQuotes();

    default boolean supportsDiscovery() {
        return false;
    }
}
