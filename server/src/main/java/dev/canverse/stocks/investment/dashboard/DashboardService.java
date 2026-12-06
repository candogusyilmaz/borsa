package dev.canverse.stocks.investment.dashboard;

import dev.canverse.stocks.account.auth.AuthenticationProvider;
import dev.canverse.stocks.common.BadRequestException;
import dev.canverse.stocks.common.DecimalMath;
import dev.canverse.stocks.common.NotFoundException;
import dev.canverse.stocks.currency.CurrencyRepository;
import dev.canverse.stocks.investment.portfolio.PortfolioReportingService;
import dev.canverse.stocks.investment.portfolio.PortfolioReportingService.MarkedPosition;
import dev.canverse.stocks.investment.portfolio.PortfolioRepository;
import dev.canverse.stocks.investment.portfolio.PortfolioSummary;
import dev.canverse.stocks.investment.trade.RealizedProfitRepository.CurrencyTotals;
import dev.canverse.stocks.investment.trade.RealizedProfitSeries;
import dev.canverse.stocks.investment.valuation.HistoricalValuationSeries;
import dev.canverse.stocks.investment.valuation.HistoricalValuationService;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Comparator;
import java.util.List;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class DashboardService {
    private final CurrencyRepository currencies;
    private final PortfolioReportingService reports;
    private final HistoricalValuationService historicalValuation;
    private final PortfolioRepository portfolios;
    private final DashboardRepository dashboards;

    @Transactional
    public void create(CreateDashboardRequest request) {
        var user = AuthenticationProvider.getUser();
        var currency = currencies.findById(Long.valueOf(request.currencyId()))
            .orElseThrow(() -> new BadRequestException("Invalid dashboard currency."));
        var dashboard = new Dashboard(user, request.name(), currency);
        for (var portfolioId : request.portfolioIds()) {
            var portfolio = portfolios.findByIdAndUserId(Long.parseLong(portfolioId), user.getId())
                .orElseThrow(() -> new BadRequestException("One or more portfolios are invalid."));
            dashboard.addPortfolio(portfolio);
        }
        dashboards.save(dashboard);
    }

    @Transactional
    public void delete(long dashboardId) {
        var dashboard = requireOwnedDashboard(dashboardId, AuthenticationProvider.getUser().getId());
        if (dashboard.isDefault()) {
            throw new BadRequestException("Cannot delete the default dashboard.");
        }
        dashboards.delete(dashboard);
    }

    public List<DashboardSummary> listDashboards() {
        return dashboards.listOwnedDashboards(AuthenticationProvider.getUser().getId());
    }

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public DashboardView getDashboard(long dashboardId) {
        var userId = AuthenticationProvider.getUser().getId();
        var dashboard = requireOwnedDashboard(dashboardId, userId);
        var currency = dashboard.getCurrency().getCode();
        var members = dashboards.listActiveMembership(dashboardId, userId);
        var ids = members.stream().map(PortfolioSummary::id).map(Long::valueOf).toList();
        var now = Instant.now();
        var rows = reports.currentPositions(userId, ids, now);
        var nativeReport = reports.nativeReport(userId, ids, rows, now);
        var marks = reports.dashboardMarks(rows, currency, now);
        var valuation = PortfolioReportingService.summarize(currency, marks, false);
        var complete = valuation.openPositionCount() == valuation.valuedPositionCount();
        var marksByPortfolio = marks.stream().collect(Collectors.groupingBy(mark -> mark.position().portfolio().id()));
        var links = members.stream().map(member -> {
            var value = PortfolioReportingService.summarize(currency, marksByPortfolio.getOrDefault(member.id(), List.of()), false);
            var weight = complete ? DecimalMath.percent(value.pricedMarketValue(), valuation.pricedMarketValue()) : null;
            return new DashboardView.LinkedPortfolio(member.id(), member.name(), value, weight);
        }).toList();
        var top = complete
            ? marks.stream()
                .sorted(Comparator.comparing(MarkedPosition::value).reversed())
                .limit(3)
                .map(mark -> new DashboardView.TopPosition(mark.position(), mark.value()))
                .toList()
            : List.<DashboardView.TopPosition>of();
        return new DashboardView(dashboard.getId().toString(), dashboard.getName(), currency, dashboard.isDefault(), valuation, links, top,
            nativeReport.profits(), summarizeSales(nativeReport.realizedTotals()));
    }

    private static DashboardView.SalesSummary summarizeSales(List<CurrencyTotals> realized) {
        long sales = 0;
        long covered = 0;
        long profitable = 0;
        for (var currency : realized) {
            sales += currency.lifetime().saleCount();
            covered += currency.lifetime().coveredSaleCount();
            profitable += currency.profitableSaleCount();
        }
        var winRate = covered == sales ? DecimalMath.percent(BigDecimal.valueOf(profitable), BigDecimal.valueOf(sales)) : null;
        return new DashboardView.SalesSummary(sales, covered, profitable, winRate);
    }

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public RealizedProfitSeries realizedSeries(long dashboardId, String currency, RealizedProfitSeries.Range range,
        RealizedProfitSeries.Grouping grouping) {
        var userId = AuthenticationProvider.getUser().getId();
        requireOwnedDashboard(dashboardId, userId);
        var ids = dashboards.listActiveMembership(dashboardId, userId).stream().map(PortfolioSummary::id).map(Long::valueOf).toList();
        return reports.series(userId, ids, currency, range, null, grouping);
    }

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public HistoricalValuationSeries historicalValuation(long dashboardId, LocalDate from, LocalDate to, String currency) {
        var userId = AuthenticationProvider.getUser().getId();
        var dashboard = requireOwnedDashboard(dashboardId, userId);
        var targetCurrency = currency == null || currency.isBlank() ? dashboard.getCurrency().getCode() : currency;
        var ids = dashboards.listActiveMembership(dashboardId, userId).stream().map(PortfolioSummary::id).map(Long::valueOf).toList();
        return historicalValuation.evaluate(userId, ids, from, to, targetCurrency);
    }

    private Dashboard requireOwnedDashboard(long dashboardId, long userId) {
        return dashboards.findByIdAndUserId(dashboardId, userId).orElseThrow(() -> new NotFoundException("Dashboard not found."));
    }
}
