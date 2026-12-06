package dev.canverse.stocks.investment.position;

import dev.canverse.stocks.investment.action.AssetAction;
import dev.canverse.stocks.investment.trade.InvestmentLedger.Exposure;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;

public final class ShareUnits {
    private ShareUnits() {}

    /** A later session proves the mark is post-action. A same-day mark needs the caller's source-specific evidence. */
    public static boolean compatible(AssetAction action, LocalDate sessionDate, Instant observedAt, boolean completedClose) {
        if (sessionDate != null && sessionDate.isAfter(action.tradingDate())) {
            return true;
        }
        if (sessionDate != null && sessionDate.isBefore(action.tradingDate())) {
            return false;
        }
        if (action.effectiveAt() != null) {
            return observedAt != null && !observedAt.isBefore(action.effectiveAt());
        }
        return sessionDate != null && completedClose;
    }

    /** Reports use a cutoff, with the most conservative ordering for a date-only action. */
    public static boolean affectsExposure(AssetAction action, Exposure exposure, Instant cutoff) {
        if (action.effectiveAt() != null) {
            return action.effectiveAt().isBefore(cutoff) && exposure.heldBefore(action.effectiveAt());
        }
        var zone = ZoneId.of(action.timezone());
        var start = action.startsAt();
        var end = action.tradingDate().plusDays(1).atStartOfDay(zone).toInstant();
        return start.isBefore(cutoff) && exposure.overlaps(start, end.isAfter(cutoff) ? cutoff : end);
    }
}
