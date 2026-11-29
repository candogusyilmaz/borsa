package dev.canverse.stocks.market.provider;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

public record CanliBorsaVerileri(List<Item> data) {
    public record Item(String symbol, BigDecimal price, BigDecimal change, Instant time) {}
}
