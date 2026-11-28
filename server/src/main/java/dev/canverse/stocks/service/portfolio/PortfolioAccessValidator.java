package dev.canverse.stocks.service.portfolio;

import dev.canverse.stocks.domain.entity.portfolio.Portfolio;
import dev.canverse.stocks.domain.exception.NotFoundException;
import dev.canverse.stocks.repository.PortfolioRepository;
import dev.canverse.stocks.security.AuthenticationProvider;

import lombok.RequiredArgsConstructor;

import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class PortfolioAccessValidator {
    private final PortfolioRepository portfolioRepository;

    public Portfolio validateAccess(Long portfolioId) {
        return validateAccess(portfolioId, AuthenticationProvider.getUser().getId());
    }

    public Portfolio validateAccess(Long portfolioId, Long userId) {
        return requireActive(
            portfolioRepository.findByIdAndUserId(portfolioId, userId).orElseThrow(() -> new NotFoundException("Portfolio not found")));
    }

    Portfolio lockForMutation(long portfolioId) {
        return requireActive(portfolioRepository.findOwnedForUpdate(portfolioId, AuthenticationProvider.getUser().getId())
            .orElseThrow(() -> new NotFoundException("Portfolio not found")));
    }

    private static Portfolio requireActive(Portfolio portfolio) {
        if (portfolio.isArchived()) {
            throw new NotFoundException("Portfolio is archived");
        }

        return portfolio;
    }
}
