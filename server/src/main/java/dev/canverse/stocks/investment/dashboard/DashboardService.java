package dev.canverse.stocks.investment.dashboard;

import dev.canverse.stocks.account.auth.AuthenticationProvider;
import dev.canverse.stocks.common.BadRequestException;
import dev.canverse.stocks.common.NotFoundException;
import dev.canverse.stocks.currency.CurrencyRepository;
import dev.canverse.stocks.investment.portfolio.PortfolioRepository;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class DashboardService {
    private final CurrencyRepository currencies;
    private final DashboardValuationRepository valuations;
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

    @Transactional(readOnly = true)
    public DashboardView getDashboard(long dashboardId) {
        var userId = AuthenticationProvider.getUser().getId();
        var dashboard = requireOwnedDashboard(dashboardId, userId);
        var currency = dashboard.getCurrency().getCode();
        return new DashboardView(dashboard.getId().toString(), dashboard.getName(), currency, dashboard.isDefault(),
            valuations.calculateMonthlyRealizedProfit(dashboardId, userId, currency),
            valuations.calculateMarketValue(dashboardId, userId, currency));
    }

    @Transactional(readOnly = true)
    public List<DashboardTrade> listTrades(long dashboardId) {
        var userId = AuthenticationProvider.getUser().getId();
        var dashboard = requireOwnedDashboard(dashboardId, userId);
        return valuations.listTrades(dashboardId, userId, dashboard.getCurrency().getCode());
    }

    private Dashboard requireOwnedDashboard(long dashboardId, long userId) {
        return dashboards.findByIdAndUserId(dashboardId, userId).orElseThrow(() -> new NotFoundException("Dashboard not found."));
    }
}
