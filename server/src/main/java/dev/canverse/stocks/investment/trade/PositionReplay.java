package dev.canverse.stocks.investment.trade;

import dev.canverse.stocks.common.BadRequestException;
import dev.canverse.stocks.investment.action.AssetAction;
import dev.canverse.stocks.investment.action.PositionSplitAdjustment;
import dev.canverse.stocks.investment.position.Position;
import dev.canverse.stocks.investment.trade.InvestmentLedger.Applied;
import dev.canverse.stocks.investment.trade.InvestmentLedger.Execution;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;

/** Maps a pure ledger result back to the managed entities in an existing portfolio transaction. */
public final class PositionReplay {
    private PositionReplay() {}

    public static void requireRecordedBalance(List<Trade> trades, BigDecimal quantity, BigDecimal basis) {
        if (trades.isEmpty() && (quantity.signum() != 0 || basis.signum() != 0)) {
            throw new BadRequestException("This position has a balance without recorded trades and requires reconciliation.");
        }
    }

    public static void reconstruct(Position position, List<Trade> trades, List<PositionSplitAdjustment> confirmations) {
        write(position, trades, confirmations, null);
    }

    public static Applied preview(long assetId, List<Trade> trades, List<PositionSplitAdjustment> confirmations, AssetAction proposed) {
        var replay = InvestmentLedger.replay(assetId, trades.stream().map(PositionReplay::execution).toList(), confirmations, proposed);
        return proposedEntry(replay);
    }

    public static Applied applyOrRecompute(Position position, List<Trade> trades, List<PositionSplitAdjustment> confirmations,
        AssetAction proposed) {
        return proposedEntry(write(position, trades, confirmations, proposed));
    }

    private static InvestmentLedger.Replay write(Position position, List<Trade> trades, List<PositionSplitAdjustment> confirmations,
        AssetAction proposed) {
        var byOrder = new HashMap<Long, Trade>();
        var executions = new ArrayList<Execution>(trades.size());
        for (var trade : trades) {
            var event = execution(trade);
            byOrder.put(event.orderId(), trade);
            executions.add(event);
        }
        InvestmentLedger.Replay replay;
        try {
            replay = InvestmentLedger.replay(position.getAsset().getId(), executions, confirmations, proposed);
        } catch (InvestmentLedger.Failure failure) {
            if (failure.kind() == InvestmentLedger.FailureKind.INCONSISTENT || failure.kind() == InvestmentLedger.FailureKind.AMBIGUOUS) {
                throw new BadRequestException(failure.getMessage());
            }
            throw failure;
        }
        for (var entry : replay.entries()) {
            if (entry.event() instanceof Execution event) {
                byOrder.get(event.orderId()).updateProjection(entry.result());
            }
        }
        position.updateBalance(replay.balance());
        return replay;
    }

    private static Applied proposedEntry(InvestmentLedger.Replay replay) {
        return replay.entries()
            .stream()
            .filter(entry -> entry.event() instanceof InvestmentLedger.Split split && split.confirmation() == null)
            .findFirst()
            .orElseThrow();
    }

    private static Execution execution(Trade trade) {
        // A mutation adds at most one execution. It sorts after persisted executions at the same instant.
        return new Execution(trade.getId() == null ? Long.MAX_VALUE : trade.getId(), trade.getExecutedAt(), trade.getType(),
            trade.getQuantity(), trade.getPrice(), trade.getCommission());
    }
}
