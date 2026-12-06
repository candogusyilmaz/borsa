package dev.canverse.stocks.investment.action;

import java.math.BigDecimal;
import java.time.Instant;

public record PositionSplitAdjustment(long positionId, AssetAction action, BigDecimal quantityBefore, BigDecimal quantityAfter,
    Instant confirmedAt, String confirmationRef) {}
