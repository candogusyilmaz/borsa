package dev.canverse.stocks.market.quote;

import java.math.BigDecimal;
import java.sql.Timestamp;

public record AssetQuote(String currencyCode, BigDecimal last, BigDecimal previousClose, Timestamp updatedAt, long assetId) {}
