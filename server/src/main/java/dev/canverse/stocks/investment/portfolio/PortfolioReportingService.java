package dev.canverse.stocks.investment.portfolio;

import dev.canverse.stocks.common.DecimalMath;
import dev.canverse.stocks.common.NotFoundException;
import dev.canverse.stocks.currency.CurrencyRepository;
import dev.canverse.stocks.currency.CurrentFx;
import dev.canverse.stocks.investment.portfolio.PortfolioReport.NativeProfit;
import dev.canverse.stocks.investment.portfolio.PortfolioReport.Valuation;
import dev.canverse.stocks.investment.portfolio.PortfolioReport.Weight;
import dev.canverse.stocks.investment.position.PositionResponse;
import dev.canverse.stocks.investment.position.PositionViewRepository;
import dev.canverse.stocks.investment.trade.RealizedProfitRepository;
import dev.canverse.stocks.investment.trade.RealizedProfitRepository.Amount;
import dev.canverse.stocks.investment.trade.RealizedProfitSeries;
import jakarta.validation.constraints.NotNull;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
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
    private final PortfolioRepository portfolios;
    private final PositionViewRepository positions;
    private final RealizedProfitRepository realized;
    private final CurrencyRepository currencies;
    private final ZoneId reportingZone;

    public PortfolioReportingService(PortfolioRepository portfolios, PositionViewRepository positions, RealizedProfitRepository realized,
        CurrencyRepository currencies, @Value("${app.reporting.timezone:Europe/Istanbul}") String reportingZone) {
        this.portfolios = portfolios;
        this.positions = positions;
        this.realized = realized;
        this.currencies = currencies;
        this.reportingZone = ZoneId.of(reportingZone);
    }

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public PortfolioReport getPortfolio(long userId, long portfolioId) {
        var portfolio = requireActivePortfolio(userId, portfolioId);
        var now = Instant.now();
        var rows = positions.listOpenPositions(userId, List.of(portfolioId), now);
        var nativeReport = nativeReport(userId, List.of(portfolioId), rows, now);
        return new PortfolioReport(portfolio.getId().toString(), portfolio.getName(), nativeReport.valuations(), nativeReport.profits());
    }

    @Transactional(readOnly = true)
    public PositionsReport listOpenPositions(long userId, Long portfolioId) {
        if (portfolioId != null) {
            requireActivePortfolio(userId, portfolioId);
        }
        var rows = positions.listOpenPositions(userId, portfolioId);
        return new PositionsReport(rows, nativeValuations(rows).values().stream().toList());
    }

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public RealizedProfitSeries portfolioSeries(long userId, long portfolioId, String currency, RealizedProfitSeries.Range range,
        LocalDate anchor) {
        requireActivePortfolio(userId, portfolioId);
        return series(userId, List.of(portfolioId), currency, range, anchor, RealizedProfitSeries.Grouping.MONTH);
    }

    public RealizedProfitSeries series(long userId, List<Long> portfolioIds, String currency, RealizedProfitSeries.Range range,
        LocalDate anchor, RealizedProfitSeries.Grouping grouping) {
        return RealizedProfitSeries.read(realized, userId, portfolioIds, currency, reportingZone, LocalDate.now(reportingZone), range,
            anchor, grouping);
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
        var rates = CurrentFx.latest(currencies, asOf);
        return rows.stream().map(row -> {
            var rate = rates.between(row.currencyCode(), reportingCurrency);
            return rate == null
                ? new MarkedPosition(row, null, null, null)
                : new MarkedPosition(row, rate.convert(row.marketValue()), rate.convert(row.remainingCostBasis()), rate.observedAt());
        }).toList();
    }

    public static Valuation summarize(String currency, List<MarkedPosition> marks, boolean includeAllocation) {
        var value = BigDecimal.ZERO;
        var basis = BigDecimal.ZERO;
        int valued = 0;
        Instant quoteAt = null;
        Instant fxAt = null;
        for (var mark : marks) {
            basis = basis == null || mark.basis() == null ? null : basis.add(mark.basis());
            fxAt = oldest(fxAt, mark.fxAt());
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
            marks.size(), valued, quoteAt, fxAt, allocation);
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

    public record MarkedPosition(PositionResponse position, BigDecimal value, BigDecimal basis, Instant fxAt) {}
}
