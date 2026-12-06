package dev.canverse.stocks.investment.position;

import dev.canverse.stocks.investment.action.AssetAction;
import dev.canverse.stocks.investment.action.CorporateActionRepository;
import dev.canverse.stocks.investment.action.PositionSplitAdjustment;
import dev.canverse.stocks.investment.position.PositionViewRepository.SessionPosition;
import dev.canverse.stocks.investment.position.SessionProfit.Window;
import dev.canverse.stocks.investment.trade.InvestmentLedger;
import dev.canverse.stocks.investment.trade.PositionCalculator;
import dev.canverse.stocks.investment.trade.Trade;
import dev.canverse.stocks.investment.trade.TradeLedgerRepository;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.ZoneId;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class SessionProfitReader {
    private final PositionViewRepository positions;
    private final TradeLedgerRepository tradeLedgers;
    private final CorporateActionRepository actions;

    /**
     * The caller must supply qualified marks for a verified session and currency. Live reporting has no such source yet.
     */
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public Map<String, SessionProfit> read(long userId, List<Long> portfolioIds, String currency, Window window, Map<String, Marks> marks) {
        var rows = positions.findForSession(userId, portfolioIds, currency, window.marketCode());
        var ids = rows.stream().map(SessionPosition::id).toList();
        var executions = tradeLedgers.findTradesByPositionIds(ids);
        var confirmed = actions.findAdjustmentsByPositionIds(ids)
            .stream()
            .collect(Collectors.groupingBy(PositionSplitAdjustment::positionId));
        var byAsset = actions.findActionsByAssetIds(rows.stream().map(SessionPosition::assetId).distinct().toList())
            .stream()
            .collect(Collectors.groupingBy(AssetAction::assetId));

        var results = new LinkedHashMap<String, SessionProfit>();
        var cutoff = window.endInclusive().plusNanos(1);
        for (var position : rows) {
            var id = Long.toString(position.id());
            var adjustments = confirmed.getOrDefault(position.id(), List.of());
            InvestmentLedger.Replay replay;
            try {
                replay = InvestmentLedger.replay(position.assetId(), executions.getOrDefault(position.id(), List.of()), adjustments);
            } catch (IllegalArgumentException ex) {
                results.put(id, null);
                continue;
            }
            var actionIds = adjustments.stream().map(adjustment -> adjustment.action().id()).collect(Collectors.toSet());
            var exposures = replay.exposures();
            if (!replay.balance().matches(position.quantity(), position.basis()) || byAsset.getOrDefault(position.assetId(), List.of())
                .stream()
                .filter(action -> !actionIds.contains(action.id()))
                .anyMatch(action -> exposures.stream().anyMatch(exposure -> ShareUnits.affectsExposure(action, exposure, cutoff)))) {
                results.put(id, null);
                continue;
            }

            var initial = BigDecimal.ZERO;
            var ending = BigDecimal.ZERO;
            var purchases = BigDecimal.ZERO;
            var proceeds = BigDecimal.ZERO;
            Instant lastExecution = null;
            boolean crossingAction = false;
            for (var entry : replay.entries()) {
                var at = entry.event().at();
                if (!at.isBefore(cutoff)) {
                    break;
                }
                if (entry.event() instanceof InvestmentLedger.Split split) {
                    var action = split.action();
                    var noLaterThan = action.effectiveAt() != null
                        ? at
                        : action.tradingDate().plusDays(1).atStartOfDay(ZoneId.of(action.timezone())).toInstant();
                    if (noLaterThan.isAfter(window.startExclusive())) {
                        crossingAction = true;
                        break;
                    }
                }
                ending = entry.after().quantity();
                if (!at.isAfter(window.startExclusive())) {
                    initial = ending;
                } else if (entry.event() instanceof InvestmentLedger.Execution execution) {
                    lastExecution = at;
                    var gross = PositionCalculator.gross(execution.quantity(), execution.price());
                    if (execution.type() == Trade.Type.BUY) {
                        purchases = purchases.add(gross);
                    } else {
                        proceeds = proceeds.add(gross);
                    }
                }
            }
            if (crossingAction) {
                results.put(id, null);
            } else if (initial.signum() > 0 || ending.signum() > 0 || lastExecution != null) {
                var quotes = marks.get(Long.toString(position.assetId()));
                results.put(id, SessionProfit.calculate(initial, quotes == null ? null : quotes.openingPrice(), ending,
                    eligibleEndPrice(quotes, window, lastExecution), purchases, proceeds));
            }
        }
        return results;
    }

    private static BigDecimal eligibleEndPrice(Marks marks, Window window, Instant lastExecution) {
        if (marks == null || marks.endingObservedAt() == null) {
            return null;
        }
        var observed = marks.endingObservedAt();
        return observed.isAfter(window.startExclusive()) && !observed.isAfter(window.endInclusive())
            && (lastExecution == null || !observed.isBefore(lastExecution)) ? marks.endingPrice() : null;
    }

    public record Marks(BigDecimal openingPrice, BigDecimal endingPrice, Instant endingObservedAt) {}
}
