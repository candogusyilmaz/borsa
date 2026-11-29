package dev.canverse.stocks.investment.portfolio;

import static dev.canverse.stocks.common.TransactionCallbacks.afterCommit;

import dev.canverse.stocks.account.auth.AuthenticationProvider;
import dev.canverse.stocks.investment.dashboard.DashboardRepository;
import java.util.List;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Slf4j
@Service
@RequiredArgsConstructor
public class PortfolioService {
    private final PortfolioRepository portfolioRepository;
    private final DashboardRepository dashboardRepository;

    private final PortfolioAccess portfolioAccess;

    @Transactional
    public void createPortfolio(String name) {
        var portfolio = new Portfolio(AuthenticationProvider.getUser(), name, "#3b82f6");
        var saved = portfolioRepository.save(portfolio);

        var defaultDashboard = dashboardRepository.findDefaultByUserId(AuthenticationProvider.getUser().getId());
        defaultDashboard.addPortfolio(portfolio);
        dashboardRepository.save(defaultDashboard);

        var portfolioId = saved != null ? saved.getId() : portfolio.getId();
        afterCommit(() -> {
            var builder = log.atInfo().addKeyValue("event", "portfolio_created");
            if (portfolioId != null) {
                builder.addKeyValue("portfolioId", portfolioId);
            }
            builder.log("Portfolio created");
        });
    }

    @Transactional
    public void archivePortfolio(long portfolioId) {
        var portfolio = portfolioAccess.lockActivePortfolio(portfolioId);

        portfolio.archive();

        portfolioRepository.save(portfolio);

        afterCommit(() -> log.atInfo()
            .addKeyValue("event", "portfolio_archived")
            .addKeyValue("portfolioId", portfolioId)
            .log("Portfolio archived"));
    }

    public List<PortfolioSummary> listActivePortfolios() {
        return portfolioRepository.findByUserIdAndArchivedFalseOrderById(AuthenticationProvider.getUser().getId())
            .stream()
            .map(p -> new PortfolioSummary(p.getId().toString(), p.getName()))
            .toList();
    }
}
