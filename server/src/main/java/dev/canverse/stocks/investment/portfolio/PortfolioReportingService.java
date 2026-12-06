package dev.canverse.stocks.investment.portfolio;

import dev.canverse.stocks.common.BadRequestException;
import dev.canverse.stocks.common.DecimalMath;
import dev.canverse.stocks.common.NotFoundException;
import dev.canverse.stocks.currency.CurrentFx;
import dev.canverse.stocks.investment.action.AssetAction;
import dev.canverse.stocks.investment.action.CorporateActionRepository;
import dev.canverse.stocks.investment.action.PositionSplitAdjustment;
import dev.canverse.stocks.investment.portfolio.PortfolioReport.NativeProfit;
import dev.canverse.stocks.investment.portfolio.PortfolioReport.Valuation;
import dev.canverse.stocks.investment.portfolio.PortfolioReport.Weight;
import dev.canverse.stocks.investment.position.PositionResponse;
import dev.canverse.stocks.investment.position.PositionValuation;
import dev.canverse.stocks.investment.position.PositionViewRepository;
import dev.canverse.stocks.investment.position.PositionViewRepository.PositionRow;
import dev.canverse.stocks.investment.position.ShareUnits;
import dev.canverse.stocks.investment.trade.InvestmentLedger;
import dev.canverse.stocks.investment.trade.RealizedProfitRepository;
import dev.canverse.stocks.investment.trade.RealizedProfitRepository.Amount;
import dev.canverse.stocks.investment.trade.RealizedProfitSeries;
import dev.canverse.stocks.investment.trade.RealizedProfitSeries.Grouping;
import dev.canverse.stocks.investment.trade.RealizedProfitSeries.Point;
import dev.canverse.stocks.investment.trade.RealizedProfitSeries.Range;
import dev.canverse.stocks.investment.trade.TradeLedgerRepository;
import dev.canverse.stocks.investment.valuation.HistoricalValuationSeries;
import dev.canverse.stocks.investment.valuation.HistoricalValuationService;
import jakarta.validation.constraints.NotNull;
import java.math.BigDecimal;
import java.time.DayOfWeek;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.TemporalAdjusters;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

@Service
public class PortfolioReportingService {
    private static final Duration MAX_MARK_AGE = Duration.ofDays(7);
    private final PortfolioRepository portfolios;
    private final PositionViewRepository positions;
    private final CorporateActionRepository actions;
    private final TradeLedgerRepository tradeLedgers;
    private final RealizedProfitRepository realized;
    private final HistoricalValuationService historicalValuation;
    private final CurrentFx currentFx;
    private final ZoneId reportingZone;

    public PortfolioReportingService(PortfolioRepository portfolios, PositionViewRepository positions, RealizedProfitRepository realized,
        CorporateActionRepository actions, TradeLedgerRepository tradeLedgers, HistoricalValuationService historicalValuation,
        CurrentFx currentFx, @Value("${app.reporting.timezone:Europe/Istanbul}") String reportingZone) {
        this.portfolios = portfolios;
        this.positions = positions;
        this.actions = actions;
        this.tradeLedgers = tradeLedgers;
        this.realized = realized;
        this.historicalValuation = historicalValuation;
        this.currentFx = currentFx;
        this.reportingZone = ZoneId.of(reportingZone);
    }

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public PortfolioReport getPortfolio(long userId, long portfolioId) {
        var portfolio = requireActivePortfolio(userId, portfolioId);
        var now = Instant.now();
        var rows = currentPositions(userId, List.of(portfolioId), now);
        var nativeReport = nativeReport(userId, List.of(portfolioId), rows, now);
        return new PortfolioReport(portfolio.getId().toString(), portfolio.getName(), nativeReport.valuations(), nativeReport.profits());
    }

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public PositionsReport listOpenPositions(long userId, Long portfolioId) {
        if (portfolioId != null) {
            requireActivePortfolio(userId, portfolioId);
        }
        var rows = currentPositions(userId, portfolioId == null ? null : List.of(portfolioId), Instant.now());
        // The list contains recorded open quantities. Uncertain closures still count against summary coverage.
        return new PositionsReport(rows.stream().filter(row -> row.quantity().signum() > 0).toList(),
            nativeValuations(rows).values().stream().toList());
    }

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public List<PositionResponse> currentPositions(long userId, List<Long> portfolioIds, Instant asOf) {
        var rows = positions.findCandidates(userId, portfolioIds);
        var byAsset = actions.findActionsByAssetIds(rows.stream().map(PositionRow::assetId).distinct().toList())
            .stream()
            .collect(Collectors.groupingBy(AssetAction::assetId));
        var affectedIds = rows.stream().filter(row -> byAsset.containsKey(row.assetId())).map(PositionRow::id).toList();
        var executions = tradeLedgers.findTradesByPositionIds(affectedIds);
        var confirmations = actions.findAdjustmentsByPositionIds(affectedIds)
            .stream()
            .collect(Collectors.groupingBy(PositionSplitAdjustment::positionId));

        var result = new ArrayList<PositionResponse>();
        var cutoff = asOf.plusNanos(1);
        for (var row : rows) {
            var assetActions = byAsset.getOrDefault(row.assetId(), List.of());
            boolean quantityKnown = true;
            if (!assetActions.isEmpty()) {
                var confirmed = confirmations.getOrDefault(row.id(), List.of());
                var confirmedIds = confirmed.stream().map(entry -> entry.action().id()).collect(Collectors.toSet());
                try {
                    var replay = InvestmentLedger.replay(row.assetId(), executions.getOrDefault(row.id(), List.of()), confirmed);
                    quantityKnown = replay.balance().matches(row.quantity(), row.basis())
                        && (replay.entries().isEmpty() || !replay.entries().getLast().event().at().isAfter(asOf));
                    if (quantityKnown && assetActions.stream().anyMatch(action -> !confirmedIds.contains(action.id()))) {
                        var exposures = replay.exposures();
                        quantityKnown = assetActions.stream()
                            .filter(action -> !confirmedIds.contains(action.id()))
                            .noneMatch(
                                action -> exposures.stream().anyMatch(exposure -> ShareUnits.affectsExposure(action, exposure, cutoff)));
                    }
                } catch (IllegalArgumentException ex) {
                    quantityKnown = false;
                }
            }
            if (quantityKnown && row.quantity().signum() == 0 && row.basis().signum() == 0) {
                continue;
            }
            result.add(currentPosition(row, assetActions, quantityKnown && row.quantity().signum() > 0, asOf));
        }
        return result;
    }

    private static PositionResponse currentPosition(PositionRow row, List<AssetAction> actions, boolean quantityKnown, Instant asOf) {
        var observation = row.quote();
        PositionResponse.Quote quote = null;
        BigDecimal eligiblePrice = null;
        if (observation != null && observation.price().signum() > 0) {
            var zone = ZoneId.of(row.timezone());
            var observed = observation.observedAt();
            var session = observation.sessionDate();
            boolean completedClose = "COMPLETED_CLOSE".equals(observation.kind());
            boolean verified = observed != null && session != null && observation.source() != null && !observation.source().isBlank()
                && (completedClose
                    ? !session.isAfter(observed.atZone(zone).toLocalDate())
                    : "INTRADAY".equals(observation.kind()) && session.equals(observed.atZone(zone).toLocalDate()));
            var time = verified ? observed : observation.quotedAt();
            if (time != null && !time.isAfter(asOf)) {
                quote = new PositionResponse.Quote(observation.price(), time, observation.dailyChangePercent());
                boolean compatible = true;
                for (var action : actions) {
                    if (!action.startsAt().isAfter(asOf)
                        && (!verified || !ShareUnits.compatible(action, session, observed, completedClose))) {
                        compatible = false;
                        break;
                    }
                }
                if (quantityKnown && compatible && !time.isBefore(asOf.minus(MAX_MARK_AGE))) {
                    eligiblePrice = observation.price();
                }
            }
        }
        var quantity = row.quantity();
        var valuation = PositionValuation.calculate(quantity, row.basis(), eligiblePrice);
        return new PositionResponse(Long.toString(row.id()), row.asset(), row.portfolio(), row.currency(), quantity,
            quantity.stripTrailingZeros().toPlainString(), row.basis(), valuation.averageAcquisitionPrice(), quote,
            quantityKnown ? valuation.marketValue() : null, quantityKnown ? valuation.unrealizedProfit() : null,
            quantityKnown ? valuation.unrealizedReturnPercentage() : null, null);
    }

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public RealizedProfitSeries portfolioSeries(long userId, long portfolioId, String currency, RealizedProfitSeries.Range range,
        LocalDate anchor) {
        requireActivePortfolio(userId, portfolioId);
        return series(userId, List.of(portfolioId), currency, range, anchor, RealizedProfitSeries.Grouping.MONTH);
    }

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public HistoricalValuationSeries portfolioHistoricalValuation(long userId, long portfolioId, LocalDate from, LocalDate to,
        String currency) {
        requireActivePortfolio(userId, portfolioId);
        return historicalValuation.evaluate(userId, List.of(portfolioId), from, to, currency);
    }

    public RealizedProfitSeries series(long userId, List<Long> portfolioIds, String currency, Range range, LocalDate requestedAnchor,
        Grouping grouping) {
        var today = LocalDate.now(reportingZone);
        var firstSale = realized.firstSaleDate(userId, portfolioIds, currency, reportingZone);
        var anchor = requestedAnchor == null ? today : requestedAnchor;
        if (anchor.isAfter(today) || anchor.getYear() < 1 || anchor.getYear() > 9998) {
            throw new BadRequestException("The reporting period is outside the supported date range.");
        }
        var week = anchor.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
        var from = switch (range) {
            case WEEK -> week;
            case YEAR -> anchor.withDayOfYear(1);
            case THREE_MONTHS -> today.minusMonths(3);
            case SIX_MONTHS -> today.minusMonths(6);
            case ALL -> firstSale == null ? today : firstSale;
        };
        var to = switch (range) {
            case WEEK -> week.plusWeeks(1);
            case YEAR -> from.plusYears(1);
            default -> today.plusDays(1);
        };
        var group = switch (range) {
            case WEEK -> Grouping.DAY;
            case YEAR -> Grouping.MONTH;
            default -> grouping;
        };
        var buckets = realized
            .buckets(userId, portfolioIds, currency, reportingZone, group.name().toLowerCase(java.util.Locale.ROOT),
                from.atStartOfDay(reportingZone).toOffsetDateTime(), to.atStartOfDay(reportingZone).toOffsetDateTime())
            .stream()
            .collect(Collectors.toMap(RealizedProfitRepository.Bucket::startDate, Function.identity()));
        var previous = switch (range) {
            case WEEK -> firstSale != null && firstSale.isBefore(from) ? from.minusWeeks(1) : null;
            case YEAR -> firstSale != null && firstSale.isBefore(from) ? from.minusYears(1) : null;
            default -> null;
        };
        var next = (range == Range.WEEK || range == Range.YEAR) && !to.isAfter(today) ? to : null;

        var points = new ArrayList<Point>();
        var running = BigDecimal.ZERO;
        long sales = 0;
        long covered = 0;
        var start = switch (group) {
            case DAY -> from;
            case WEEK -> from.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
            case MONTH -> from.withDayOfMonth(1);
        };
        for (var date = start; date.isBefore(to);date = switch (group) {
            case DAY -> date.plusDays(1);
            case WEEK -> date.plusWeeks(1);
            case MONTH -> date.plusMonths(1);
        }) {
            var bucket = buckets.get(date);
            var amount = bucket == null ? RealizedProfitRepository.Amount.EMPTY : bucket.amount();
            sales += amount.saleCount();
            covered += amount.coveredSaleCount();
            running = running == null || amount.profit() == null ? null : running.add(amount.profit());
            points.add(new Point(date, amount.profit(), running, amount.saleCount(), amount.coveredSaleCount()));
        }
        return new RealizedProfitSeries(currency, reportingZone.getId(), from, to, previous, next,
            new RealizedProfitRepository.Amount(running, sales, covered), points);
    }

    public NativeReport nativeReport(long userId, List<Long> portfolioIds, List<PositionResponse> rows, Instant asOf) {
        var valuations = nativeValuations(rows);
        var month = asOf.atZone(reportingZone).toLocalDate().withDayOfMonth(1);
        var results = realized.totals(userId, portfolioIds, month.atStartOfDay(reportingZone).toOffsetDateTime(),
            month.plusMonths(1).atStartOfDay(reportingZone).toOffsetDateTime());
        var byCurrency = results.stream()
            .collect(Collectors.toMap(RealizedProfitRepository.CurrencyTotals::currencyCode, Function.identity()));
        for (var entry : results) {
            valuations.computeIfAbsent(entry.currencyCode(), code -> summarize(code, List.of(), false));
        }

        var profits = new ArrayList<NativeProfit>();
        for (var valuation : valuations.values()) {
            var totals = byCurrency.get(valuation.currencyCode());
            var lifetime = totals == null ? Amount.EMPTY : totals.lifetime();
            var currentMonth = totals == null ? Amount.EMPTY : totals.currentMonth();
            var unrealized = valuation.unrealizedProfit();
            var investmentProfit = lifetime.profit() == null || unrealized == null ? null : lifetime.profit().add(unrealized);
            profits.add(new NativeProfit(valuation.currencyCode(), lifetime, currentMonth, investmentProfit, null));
        }
        return new NativeReport(List.copyOf(valuations.values()), profits, results);
    }

    public List<MarkedPosition> dashboardMarks(List<PositionResponse> rows, String reportingCurrency, Instant asOf) {
        var rates = currentFx.latest(asOf);
        return rows.stream().map(row -> {
            var rate = rates.between(row.currencyCode(), reportingCurrency);
            return rate == null
                ? new MarkedPosition(row, null, null, null)
                : new MarkedPosition(row, rate.convert(row.marketValue()), rate.convert(row.remainingCostBasis()), rate.fixingDate());
        }).toList();
    }

    public static Valuation summarize(String currency, List<MarkedPosition> marks, boolean includeAllocation) {
        var value = BigDecimal.ZERO;
        var basis = BigDecimal.ZERO;
        int valued = 0;
        Instant quoteAt = null;
        LocalDate fxDate = null;
        for (var mark : marks) {
            basis = basis == null || mark.basis() == null ? null : basis.add(mark.basis());
            if (mark.fxRateDate() != null) {
                fxDate = mark.fxRateDate();
            }
            if (mark.value() != null) {
                value = value.add(mark.value());
                valued++;
                quoteAt = oldest(quoteAt, mark.position().quote().observedAt());
            }
        }
        boolean complete = valued == marks.size();
        var profit = complete && basis != null ? value.subtract(basis) : null;
        var allocation = new ArrayList<Weight>();
        if (includeAllocation && complete && value.signum() > 0) {
            var total = value;
            marks.stream()
                .sorted(Comparator.comparing(MarkedPosition::value).reversed())
                .map(mark -> new Weight(mark.position().id(), DecimalMath.percent(mark.value(), total)))
                .forEach(allocation::add);
        }
        return new Valuation(currency, valued > 0 || complete ? value : null, basis, profit, DecimalMath.percent(profit, basis),
            marks.size(), valued, quoteAt, fxDate, allocation);
    }

    private static Instant oldest(Instant first, Instant second) {
        return first == null || second != null && second.isBefore(first) ? second : first;
    }

    private static Map<String, Valuation> nativeValuations(List<PositionResponse> rows) {
        var groups = rows.stream().collect(Collectors.groupingBy(PositionResponse::currencyCode, TreeMap::new, Collectors.toList()));
        var result = new TreeMap<String, Valuation>();
        groups.forEach((currency, group) -> result.put(currency, summarize(currency,
            group.stream().map(row -> new MarkedPosition(row, row.marketValue(), row.remainingCostBasis(), null)).toList(), true)));
        return result;
    }

    private Portfolio requireActivePortfolio(long userId, long portfolioId) {
        return portfolios.findByIdAndUserId(portfolioId, userId)
            .filter(portfolio -> !portfolio.isArchived())
            .orElseThrow(() -> new NotFoundException("Portfolio not found."));
    }

    public record PositionsReport(@NotNull List<PositionResponse> positions, @NotNull List<Valuation> valuations) {}

    public record NativeReport(List<Valuation> valuations, List<NativeProfit> profits,
        List<RealizedProfitRepository.CurrencyTotals> realizedTotals) {}

    public record MarkedPosition(PositionResponse position, BigDecimal value, BigDecimal basis, LocalDate fxRateDate) {}
}
