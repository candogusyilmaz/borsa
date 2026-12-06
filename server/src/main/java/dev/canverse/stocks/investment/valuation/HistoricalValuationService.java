package dev.canverse.stocks.investment.valuation;

import dev.canverse.stocks.common.BadRequestException;
import dev.canverse.stocks.currency.CurrencyRepository;
import dev.canverse.stocks.currency.CurrentFx;
import dev.canverse.stocks.investment.action.AssetAction;
import dev.canverse.stocks.investment.action.CorporateActionRepository;
import dev.canverse.stocks.investment.action.PositionSplitAdjustment;
import dev.canverse.stocks.investment.position.PositionValuation;
import dev.canverse.stocks.investment.position.ShareUnits;
import dev.canverse.stocks.investment.trade.InvestmentLedger;
import dev.canverse.stocks.investment.trade.InvestmentLedger.Execution;
import dev.canverse.stocks.investment.trade.InvestmentLedger.Exposure;
import dev.canverse.stocks.investment.trade.InvestmentLedger.Split;
import dev.canverse.stocks.investment.trade.TradeLedgerRepository;
import dev.canverse.stocks.investment.valuation.HistoricalValuationRepository.OwnedPositionRow;
import dev.canverse.stocks.investment.valuation.HistoricalValuationRepository.PriceRange;
import dev.canverse.stocks.investment.valuation.HistoricalValuationRepository.Session;
import dev.canverse.stocks.investment.valuation.HistoricalValuationSeries.ValuationPoint;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.NavigableMap;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class HistoricalValuationService {
    private static final long MAX_DAYS = 5500;

    private final CurrencyRepository currencies;
    private final CurrentFx currentFx;
    private final CorporateActionRepository corporateActions;
    private final HistoricalValuationRepository repository;
    private final TradeLedgerRepository tradeLedgers;

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public HistoricalValuationSeries evaluate(long userId, List<Long> portfolioIds, LocalDate from, LocalDate to,
        String reportingCurrency) {
        validateRequest(from, to, reportingCurrency);
        if (portfolioIds.isEmpty()) {
            return zeroSeries(reportingCurrency, from, to);
        }

        var ownedRows = repository.findOwnedPositions(userId, portfolioIds);
        if (ownedRows.isEmpty()) {
            return zeroSeries(reportingCurrency, from, to);
        }

        var positionIds = ownedRows.stream().map(OwnedPositionRow::positionId).toList();
        var assetIds = ownedRows.stream().map(OwnedPositionRow::assetId).distinct().toList();
        var tradesByPosition = tradeLedgers.findTradesByPositionIds(positionIds);
        var actionsByAsset = corporateActions.findActionsByAssetIds(assetIds).stream().collect(Collectors.groupingBy(AssetAction::assetId));
        var adjustmentsByPosition = corporateActions.findAdjustmentsByPositionIds(positionIds)
            .stream()
            .collect(Collectors.groupingBy(PositionSplitAdjustment::positionId));

        var endExclusive = to.plusDays(1);
        var qualifiers = new ArrayList<PositionQualifier>(ownedRows.size());
        boolean needsExternalFx = false;
        for (var pos : ownedRows) {
            qualifiers.add(qualifyPosition(pos, tradesByPosition.getOrDefault(pos.positionId(), List.of()),
                adjustmentsByPosition.getOrDefault(pos.positionId(), List.of()), actionsByAsset.getOrDefault(pos.assetId(), List.of()),
                from, endExclusive));
            if (pos.quoteCurrencyCode() != null && !pos.quoteCurrencyCode().equals(reportingCurrency)) {
                needsExternalFx = true;
            }
        }

        var fxByDay = needsExternalFx ? currentFx.historical(from, to) : Map.<LocalDate, CurrentFx.Fixing>of();
        var marketIds = qualifiers.stream()
            .filter(pos -> !pos.quantityChanges.isEmpty() && pos.row.quoteCurrencyCode() != null)
            .map(pos -> pos.row.marketId())
            .distinct()
            .toList();
        var calendar = new HashMap<Long, MarketDay[]>();
        if (!marketIds.isEmpty()) {
            repository.findSessions(marketIds, to).forEach((id, sessions) -> calendar.put(id, projectCalendar(sessions, from, to)));
        }
        var prices = repository.findRawCloses(priceRanges(qualifiers, calendar, from, endExclusive).values());

        long firstDay = from.toEpochDay();
        int dayCount = Math.toIntExact(endExclusive.toEpochDay() - firstDay);
        var accumulators = new DayAccumulator[dayCount];
        for (int i = 0; i < dayCount; i++) {
            accumulators[i] = new DayAccumulator(from.plusDays(i));
        }
        for (var position : qualifiers) {
            var marketDays = calendar.get(position.row.marketId());
            var assetPrices = prices.getOrDefault(position.row.assetId(), Map.of());
            var quantity = BigDecimal.ZERO;
            for (int i = 0; i < dayCount; i++) {
                var day = accumulators[i].day;
                var change = position.quantityChanges.get(day);
                if (change != null) {
                    quantity = quantity.add(change);
                }
                evaluatePositionDay(accumulators[i], position, day, quantity, marketDays == null ? null : marketDays[i], assetPrices,
                    reportingCurrency, fxByDay.get(day));
            }
        }

        var points = new ArrayList<ValuationPoint>(dayCount);
        for (var accumulator : accumulators) {
            points.add(accumulator.finish());
        }
        return new HistoricalValuationSeries(reportingCurrency, from, to, points);
    }

    private static MarketDay[] projectCalendar(List<Session> sessions, LocalDate from, LocalDate to) {
        var result = new MarketDay[Math.toIntExact(to.toEpochDay() - from.toEpochDay() + 1)];
        var tradingDays = new HashMap<LocalDate, Session>();
        var activations = new HashMap<LocalDate, Session>();
        for (var session : sessions) {
            tradingDays.put(session.date(), session);
            if (session.eligibleDay() != null && !session.eligibleDay().isAfter(to)) {
                // Rows are in trading-date order. A collision activates only the later session.
                activations.put(session.eligibleDay(), session);
            }
        }

        // Include pre-range sessions, including those whose first eligible day falls in the requested range.
        var firstSession = sessions.getFirst().date();
        var scanFrom = firstSession.isBefore(from) ? firstSession : from;
        LocalDate lastGap = null;
        Session expected = null;
        for (var day = scanFrom; !day.isAfter(to); day = day.plusDays(1)) {
            var ready = activations.get(day);
            if (ready != null && (expected == null || ready.date().isAfter(expected.date()))) {
                expected = ready;
            }
            var today = tradingDays.get(day);
            if (today == null) {
                lastGap = day;
            }
            if (today != null && !day.isBefore(from) && expected != null && (lastGap == null || lastGap.isBefore(expected.date()))
                && (today.eligibleDay() == null || !today.eligibleDay().isAfter(day))) {
                result[dayIndex(day, from.toEpochDay())] = new MarketDay(expected.date(), expected.opensAt(), expected.closesAt());
            }
        }
        return result;
    }

    private static Map<Long, PriceRange> priceRanges(List<PositionQualifier> qualifiers, Map<Long, MarketDay[]> calendar, LocalDate from,
        LocalDate endExclusive) {
        var ranges = new HashMap<Long, PriceRange>();
        for (var pos : qualifiers) {
            var days = calendar.get(pos.row.marketId());
            if (days == null || pos.row.quoteCurrencyCode() == null || pos.quantityChanges.isEmpty()) {
                continue;
            }
            var end = pos.gap == null ? endExclusive : minDate(endExclusive, pos.gap.day());
            LocalDate firstHeld = null;
            LocalDate lastHeldExclusive = null;
            var quantity = BigDecimal.ZERO;
            for (var change : pos.quantityChanges.headMap(end, false).entrySet()) {
                if (quantity.signum() > 0) {
                    lastHeldExclusive = change.getKey();
                }
                quantity = quantity.add(change.getValue());
                if (firstHeld == null && quantity.signum() > 0) {
                    firstHeld = change.getKey();
                }
            }
            if (firstHeld == null) {
                continue;
            }
            if (quantity.signum() > 0) {
                lastHeldExclusive = end;
            }
            var day = firstHeld;
            for (int i = dayIndex(day, from.toEpochDay()); day.isBefore(lastHeldExclusive); day = day.plusDays(1), i++) {
                var mark = days[i];
                if (mark != null) {
                    long asset = pos.row.assetId();
                    var date = mark.expectedPriceDate();
                    ranges.computeIfAbsent(asset, ignored -> new PriceRange(asset, pos.row.quoteCurrencyCode(), date)).include(date);
                }
            }
        }
        return ranges;
    }

    private static int dayIndex(LocalDate day, long firstDay) {
        return Math.toIntExact(day.toEpochDay() - firstDay);
    }

    private void evaluatePositionDay(DayAccumulator acc, PositionQualifier pos, LocalDate day, BigDecimal qty, MarketDay marketDay,
        Map<LocalDate, BigDecimal> prices, String reportingCurrency, CurrentFx.Fixing fixing) {
        if (pos.ambiguousActionDays.contains(day)) {
            acc.recordMissing("UNRECONCILED_QUANTITY");
            return;
        }
        if (pos.gap != null && !day.isBefore(pos.gap.day())) {
            acc.recordMissing(pos.gap.reason());
            return;
        }
        if (qty.signum() < 0) {
            acc.recordMissing("UNRECONCILED_QUANTITY");
            return;
        }
        if (qty.signum() == 0) {
            return;
        }
        if (pos.row.quoteCurrencyCode() == null) {
            acc.recordMissing("UNQUALIFIED_LISTING");
            return;
        }
        if (marketDay == null) {
            acc.recordMissing("MISSING_CALENDAR");
            return;
        }
        var expectedPriceDate = marketDay.expectedPriceDate();
        if ((pos.row.listedFrom() != null && (day.isBefore(pos.row.listedFrom()) || expectedPriceDate.isBefore(pos.row.listedFrom())))
            || (pos.row.listedUntil() != null && !day.isBefore(pos.row.listedUntil()))) {
            acc.recordMissing("OUTSIDE_LISTING");
            return;
        }
        if (hasIncompatibleShareUnits(pos, day, marketDay)) {
            acc.recordMissing("INCOMPATIBLE_SHARE_UNITS");
            return;
        }
        var closePrice = prices.get(expectedPriceDate);
        if (closePrice == null) {
            acc.recordMissing("MISSING_CLOSE");
            return;
        }

        var nativeValue = PositionValuation.mark(qty, closePrice);
        if (pos.row.quoteCurrencyCode().equals(reportingCurrency)) {
            acc.recordValued(nativeValue, expectedPriceDate, null);
            return;
        }
        var rate = fixing == null ? null : fixing.between(pos.row.quoteCurrencyCode(), reportingCurrency);
        if (rate == null) {
            acc.recordMissing("MISSING_FX");
            return;
        }
        acc.recordValued(rate.convert(nativeValue), expectedPriceDate, rate.fixingDate());
    }

    private static boolean hasIncompatibleShareUnits(PositionQualifier pos, LocalDate day, MarketDay marketDay) {
        var expectedPriceDate = marketDay.expectedPriceDate();
        // A verified open also establishes a lower bound for the close of that session.
        var verifiedPriceBoundary = marketDay.expectedClosesAt() != null ? marketDay.expectedClosesAt() : marketDay.expectedOpensAt();
        for (var step : pos.actionDays) {
            if (step.reportingDay().isAfter(day)) {
                continue;
            }
            var act = step.action();
            if (!ShareUnits.compatible(act, expectedPriceDate, verifiedPriceBoundary, true)) {
                return true;
            }
        }
        return false;
    }

    private static PositionQualifier qualifyPosition(OwnedPositionRow row, List<Execution> trades,
        List<PositionSplitAdjustment> confirmedAdjustments, List<AssetAction> allAssetActions, LocalDate from, LocalDate endExclusive) {
        if (trades.isEmpty()) {
            if (row.materializedQuantity().signum() != 0 || row.materializedCostBasis().signum() != 0 || !confirmedAdjustments.isEmpty()) {
                return PositionQualifier.unreconciled(row, from);
            }
            return new PositionQualifier(row, null, Set.of(), List.of(), Collections.emptyNavigableMap());
        }

        var zone = ZoneId.of(row.timezone());
        var toCutoff = endExclusive.atStartOfDay(ZoneOffset.UTC).toInstant();
        var changes = new TreeMap<LocalDate, BigDecimal>();
        var firstTrade = trades.stream().map(Execution::at).min(Instant::compareTo).orElseThrow();
        var firstTradeUtcDay = LocalDate.ofInstant(firstTrade, ZoneOffset.UTC);
        var confirmedIds = new HashSet<Long>();
        for (var adjustment : confirmedAdjustments) {
            confirmedIds.add(adjustment.action().id());
        }
        var unconfirmedOrUnsupported = allAssetActions.stream().filter(action -> !confirmedIds.contains(action.id())).toList();

        InvestmentLedger.Replay replay;
        try {
            replay = InvestmentLedger.replay(row.assetId(), trades, confirmedAdjustments);
        } catch (IllegalArgumentException ex) {
            return PositionQualifier.unreconciled(row, firstTradeUtcDay);
        }
        if (!replay.balance().matches(row.materializedQuantity(), row.materializedCostBasis())) {
            return PositionQualifier.unreconciled(row, firstTradeUtcDay);
        }

        var ambiguousDays = new HashSet<LocalDate>();
        for (var entry : replay.entries()) {
            var eventAt = entry.event().at();
            var quantityDay = LocalDate.ofInstant(eventAt, ZoneOffset.UTC);
            if (entry.event() instanceof Split split) {
                var action = split.action();
                var firstPossibleDay = quantityDay;
                quantityDay = reportingDay(action, zone);
                if (action.effectiveAt() == null && firstPossibleDay.isBefore(quantityDay)) {
                    firstPossibleDay.datesUntil(quantityDay).forEach(ambiguousDays::add);
                }
            }
            recordQuantityChange(changes, from, endExclusive, quantityDay, entry.after().quantity().subtract(entry.before().quantity()));
        }

        LocalDate earliestUnresolved = null;
        LocalDate earliestUncovered = null;
        for (var exposure : replay.exposures()) {
            earliestUnresolved = minDate(earliestUnresolved, checkUnresolvedInterval(exposure, toCutoff, unconfirmedOrUnsupported));
            earliestUncovered = minDate(earliestUncovered,
                checkUncoveredInterval(exposure, toCutoff, zone, row.coveredFrom(), row.coveredUntil(), row.listedUntil()));
        }

        CoverageGap gap = null;
        if (earliestUnresolved != null && (earliestUncovered == null || !earliestUnresolved.isAfter(earliestUncovered))) {
            gap = new CoverageGap(earliestUnresolved, "UNRESOLVED_ACTION");
        } else if (earliestUncovered != null) {
            gap = new CoverageGap(earliestUncovered, "UNKNOWN_ACTION_COVERAGE");
        }
        var actionDays = allAssetActions.stream().map(action -> new ReportingAction(action, reportingDay(action, zone))).toList();
        return new PositionQualifier(row, gap, ambiguousDays, actionDays, changes);
    }

    private static void recordQuantityChange(TreeMap<LocalDate, BigDecimal> changes, LocalDate from, LocalDate endExclusive, LocalDate day,
        BigDecimal delta) {
        if (day.isBefore(endExclusive)) {
            changes.merge(day.isBefore(from) ? from : day, delta, BigDecimal::add);
        }
    }

    private static LocalDate reportingDay(AssetAction action, ZoneId zone) {
        return action.effectiveAt() == null
            ? dateOnlyReportingDay(action.tradingDate(), zone)
            : LocalDate.ofInstant(action.effectiveAt(), ZoneOffset.UTC);
    }

    static LocalDate dateOnlyReportingDay(LocalDate tradingDate, ZoneId zone) {
        var followingDate = tradingDate.plusDays(1);
        var midnight = followingDate.atStartOfDay();
        var rules = zone.getRules();
        var transition = rules.getTransition(midnight);
        // Match PostgreSQL AT TIME ZONE for reporting eligibility. Replay still uses Java's atStartOfDay(zone).
        var offset = transition == null
            ? rules.getOffset(midnight)
            : (transition.isGap() ? transition.getOffsetBefore() : transition.getOffsetAfter());
        return offset.getTotalSeconds() < 0 ? followingDate : tradingDate;
    }

    private static LocalDate checkUnresolvedInterval(Exposure exposure, Instant cutoff, List<AssetAction> unresolved) {
        LocalDate earliest = null;
        for (var action : unresolved) {
            if (ShareUnits.affectsExposure(action, exposure, cutoff)) {
                var startsAt = action.startsAt();
                var firstAffected = startsAt.isBefore(exposure.openedAt()) ? exposure.openedAt() : startsAt;
                earliest = minDate(earliest, LocalDate.ofInstant(firstAffected, ZoneOffset.UTC));
            }
        }
        return earliest;
    }

    private static LocalDate checkUncoveredInterval(Exposure exposure, Instant cutoff, ZoneId zone, LocalDate coveredFrom,
        LocalDate coveredUntil, LocalDate listedUntil) {
        var openedAt = exposure.openedAt();
        if (!openedAt.isBefore(cutoff)) {
            return null;
        }
        var openedUtc = LocalDate.ofInstant(openedAt, ZoneOffset.UTC);
        if (coveredFrom == null || coveredUntil == null) {
            return openedUtc;
        }
        var openedLocal = openedAt.atZone(zone).toLocalDate();
        if (listedUntil != null && !openedLocal.isBefore(listedUntil)) {
            return null;
        }
        if (openedLocal.isBefore(coveredFrom)) {
            return openedUtc;
        }
        if (listedUntil != null && !coveredUntil.isBefore(listedUntil)) {
            return null;
        }
        var coverageEnd = coveredUntil.atStartOfDay(zone).toInstant();
        var closedAt = exposure.closedAt();
        if (coverageEnd.isBefore(cutoff) && (closedAt == null || closedAt.isAfter(coverageEnd))) {
            return coverageEnd.isBefore(openedAt) ? openedUtc : LocalDate.ofInstant(coverageEnd, ZoneOffset.UTC);
        }
        return null;
    }

    private static LocalDate minDate(LocalDate first, LocalDate second) {
        if (first == null) {
            return second;
        }
        if (second == null) {
            return first;
        }
        return first.isBefore(second) ? first : second;
    }

    private void validateRequest(LocalDate from, LocalDate to, String reportingCurrency) {
        if (from == null || to == null || from.isAfter(to)) {
            throw new BadRequestException("Historical valuation requires a valid from..to date range.");
        }
        if (to.isAfter(LocalDate.now(ZoneOffset.UTC)) || from.getYear() < 1990) {
            throw new BadRequestException("Requested historical valuation range is outside supported bounds.");
        }
        if (ChronoUnit.DAYS.between(from, to) + 1 > MAX_DAYS) {
            throw new BadRequestException("Requested historical valuation range exceeds maximum span of " + MAX_DAYS + " days.");
        }
        var currency = reportingCurrency == null ? null : currencies.findByCode(reportingCurrency);
        if (currency == null || !currency.isActive()) {
            throw new BadRequestException("Invalid or inactive reporting currency.");
        }
    }

    private static HistoricalValuationSeries zeroSeries(String currencyCode, LocalDate from, LocalDate to) {
        int days = Math.toIntExact(ChronoUnit.DAYS.between(from, to) + 1);
        var points = new ArrayList<ValuationPoint>(days);
        for (var day = from; !day.isAfter(to); day = day.plusDays(1)) {
            points.add(new ValuationPoint(day, BigDecimal.ZERO, BigDecimal.ZERO, 0, 0, null, null, List.of()));
        }
        return new HistoricalValuationSeries(currencyCode, from, to, points);
    }

    private static final class DayAccumulator {
        private final LocalDate day;
        private BigDecimal sum = BigDecimal.ZERO;
        private int inScope;
        private int valued;
        private LocalDate oldestPriceDate;
        private LocalDate fxRateDate;
        private Set<String> missingReasons;

        DayAccumulator(LocalDate day) {
            this.day = day;
        }

        void recordValued(BigDecimal value, LocalDate priceDate, LocalDate fixingDate) {
            inScope++;
            valued++;
            sum = sum.add(value);
            if (oldestPriceDate == null || priceDate.isBefore(oldestPriceDate)) {
                oldestPriceDate = priceDate;
            }
            if (fixingDate != null) {
                fxRateDate = fixingDate;
            }
        }

        void recordMissing(String reason) {
            inScope++;
            if (missingReasons == null) {
                missingReasons = new TreeSet<>();
            }
            missingReasons.add(reason);
        }

        ValuationPoint finish() {
            boolean complete = valued == inScope;
            var marketValue = complete ? sum : null;
            var pricedSubtotal = valued > 0 || complete ? sum : null;
            var reasons = missingReasons == null ? List.<String>of() : List.copyOf(missingReasons);
            return new ValuationPoint(day, marketValue, pricedSubtotal, inScope, valued, oldestPriceDate, fxRateDate, reasons);
        }
    }

    private record MarketDay(LocalDate expectedPriceDate, Instant expectedOpensAt, Instant expectedClosesAt) {}

    private record ReportingAction(AssetAction action, LocalDate reportingDay) {}

    private record CoverageGap(LocalDate day, String reason) {}

    private record PositionQualifier(OwnedPositionRow row, CoverageGap gap, Set<LocalDate> ambiguousActionDays,
        List<ReportingAction> actionDays, NavigableMap<LocalDate, BigDecimal> quantityChanges) {

        static PositionQualifier unreconciled(OwnedPositionRow row, LocalDate fromDay) {
            return new PositionQualifier(row, new CoverageGap(fromDay, "UNRECONCILED_QUANTITY"), Set.of(), List.of(),
                Collections.emptyNavigableMap());
        }
    }
}
