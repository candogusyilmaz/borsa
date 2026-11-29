package dev.canverse.stocks.market.quote;

import java.math.BigDecimal;
import java.time.Instant;

public record MarketQuote(String symbol, String name, String currencyCode, BigDecimal last, BigDecimal previousClose, Instant updatedAt) {}
