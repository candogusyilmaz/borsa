package dev.canverse.stocks.investment.trade;

import dev.canverse.stocks.investment.action.AssetAction;
import dev.canverse.stocks.investment.action.PositionSplitAdjustment;
import dev.canverse.stocks.investment.trade.PositionCalculator.Balance;
import dev.canverse.stocks.investment.trade.PositionCalculator.Result;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/** The chronological rules for one position. Recording order, market marks and persistence belong to callers. */
public final class InvestmentLedger {
    private static final Comparator<Event> ORDER = Comparator.comparing(Event::at)
        .thenComparing(event -> event instanceof Execution)
        .thenComparingLong(Event::orderId);

    private InvestmentLedger() {}

    public sealed interface Event permits Execution, Split {
        Instant at();
        long orderId();
    }

    public record Execution(long orderId, Instant at, Trade.Type type, BigDecimal quantity, BigDecimal price,
        BigDecimal commission) implements Event {}

    // A proposal has no confirmation. A persisted confirmation carries both quantity anchors together.
    public record Split(AssetAction action, PositionSplitAdjustment confirmation) implements Event {
        @Override
        public long orderId() {
            return action.id();
        }

        @Override
        public Instant at() {
            return action.startsAt();
        }
    }

    public record Applied(Event event, Balance before, Result result) {
        public Balance after() {
            return result.balance();
        }
    }

    public record Exposure(Instant openedAt, Instant closedAt) {
        // An action runs before an execution tied at the same instant.
        public boolean heldBefore(Instant at) {
            return openedAt.isBefore(at) && (closedAt == null || !closedAt.isBefore(at));
        }

        public boolean overlaps(Instant start, Instant end) {
            return openedAt.isBefore(end) && (closedAt == null || closedAt.isAfter(start));
        }
    }

    public record Replay(List<Applied> entries, Balance balance) {
        public List<Exposure> exposures() {
            var intervals = new ArrayList<Exposure>();
            Instant openedAt = null;
            for (var entry : entries) {
                if (entry.before().quantity().signum() == 0 && entry.after().quantity().signum() > 0) {
                    openedAt = entry.event().at();
                } else if (entry.before().quantity().signum() > 0 && entry.after().quantity().signum() == 0) {
                    intervals.add(new Exposure(openedAt, entry.event().at()));
                    openedAt = null;
                }
            }
            if (openedAt != null) {
                intervals.add(new Exposure(openedAt, null));
            }
            return intervals;
        }
    }

    public static Replay replay(long assetId, List<Execution> executions, List<PositionSplitAdjustment> confirmations) {
        return replay(assetId, executions, confirmations, null);
    }

    static Replay replay(long assetId, List<Execution> executions, List<PositionSplitAdjustment> confirmations, AssetAction proposal) {
        var events = new ArrayList<Event>(executions);
        // The database enforces one action per asset/date and one confirmation per action/position.
        for (var confirmed : confirmations) {
            if (proposal == null || confirmed.action().id() != proposal.id()) {
                events.add(new Split(confirmed.action(), confirmed));
            }
        }
        if (proposal != null) {
            events.add(new Split(proposal, null));
        }
        events.sort(ORDER);

        var entries = new ArrayList<Applied>(events.size());
        var balance = Balance.EMPTY;
        for (Event event : events) {
            Result result;
            if (event instanceof Execution execution) {
                if (execution.commission().signum() != 0) {
                    throw new Failure(FailureKind.INCONSISTENT,
                        "This position contains a trade with commission and requires reconciliation.");
                }
                result = PositionCalculator.apply(balance, execution.type(), execution.quantity(), execution.price());
            } else {
                var split = (Split) event;
                var action = split.action();
                if (action.assetId() != assetId || action.kind() == AssetAction.Kind.UNSUPPORTED) {
                    throw new Failure(FailureKind.INCONSISTENT, "Corporate action asset or kind is incompatible with this ledger.");
                }
                if (action.effectiveAt() == null) {
                    var start = split.at();
                    var end = action.tradingDate().plusDays(1).atStartOfDay(ZoneId.of(action.timezone())).toInstant();
                    if (executions.stream().anyMatch(trade -> !trade.at().isBefore(start) && trade.at().isBefore(end))) {
                        throw new Failure(FailureKind.AMBIGUOUS, "Ambiguous event ordering on " + action.tradingDate()
                            + ": corporate action lacks a verified effective timestamp and coincides with a trade on that date.");
                    }
                }
                var confirmed = split.confirmation();
                if (confirmed != null) {
                    verifyAnchor(action, "before", confirmed.quantityBefore(), balance.quantity());
                }
                Balance adjusted;
                try {
                    adjusted = PositionCalculator.adjustQuantity(balance, action.oldUnits(), action.newUnits());
                } catch (PositionCalculator.AdjustmentFailure ex) {
                    throw new Failure(ex.zeroExposure ? FailureKind.ZERO_EXPOSURE : FailureKind.UNREPRESENTABLE, ex.getMessage(), ex);
                }
                if (confirmed != null) {
                    verifyAnchor(action, "after", confirmed.quantityAfter(), adjusted.quantity());
                }
                result = new Result(adjusted, null, null);
            }
            entries.add(new Applied(event, balance, result));
            balance = result.balance();
        }
        return new Replay(entries, balance);
    }

    private static void verifyAnchor(AssetAction action, String boundary, BigDecimal expected, BigDecimal actual) {
        if (expected.compareTo(actual) != 0) {
            throw new Failure(FailureKind.INCONSISTENT,
                "This change alters the position quantity " + boundary + " a confirmed corporate action on " + action.tradingDate()
                    + " (expected " + expected.stripTrailingZeros().toPlainString() + ", got " + actual.stripTrailingZeros().toPlainString()
                    + ") and requires adjustment reconciliation.");
        }
    }

    public enum FailureKind {
        INCONSISTENT, AMBIGUOUS, ZERO_EXPOSURE, UNREPRESENTABLE
    }

    public static final class Failure extends IllegalArgumentException {
        private final FailureKind kind;

        private Failure(FailureKind kind, String message) {
            this(kind, message, null);
        }

        private Failure(FailureKind kind, String message, Throwable cause) {
            super(message, cause);
            this.kind = kind;
        }

        public FailureKind kind() {
            return kind;
        }
    }
}
