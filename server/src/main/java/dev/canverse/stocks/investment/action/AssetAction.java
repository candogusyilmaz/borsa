package dev.canverse.stocks.investment.action;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Objects;

public record AssetAction(long id, long assetId, String timezone, LocalDate tradingDate, Instant effectiveAt, Kind kind, Long oldUnits,
    Long newUnits, String sourceRef) {
    public enum Kind {
        SPLIT, REVERSE_SPLIT, UNSUPPORTED
    }

    public Instant startsAt() {
        return effectiveAt != null ? effectiveAt : tradingDate.atStartOfDay(ZoneId.of(timezone)).toInstant();
    }

    boolean hasTerms(Instant effectiveAt, Kind kind, Long oldUnits, Long newUnits) {
        return this.kind == kind && Objects.equals(this.effectiveAt, effectiveAt) && Objects.equals(this.oldUnits, oldUnits)
            && Objects.equals(this.newUnits, newUnits);
    }

}
