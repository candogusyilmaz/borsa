package dev.canverse.stocks.investment.portfolio;

import dev.canverse.stocks.account.auth.AuthenticationProvider;
import dev.canverse.stocks.common.NotFoundException;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class PortfolioAccess {
    private final PortfolioRepository portfolios;

    public Portfolio lockActivePortfolio(long portfolioId) {
        var portfolio = portfolios.findOwnedForUpdate(portfolioId, AuthenticationProvider.getUser().getId())
            .orElseThrow(() -> new NotFoundException("Portfolio not found"));
        if (portfolio.isArchived()) {
            throw new NotFoundException("Portfolio is archived");
        }
        return portfolio;
    }
}
