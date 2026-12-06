package dev.canverse.stocks.investment.portfolio;

import dev.canverse.stocks.account.auth.AuthenticationProvider;
import dev.canverse.stocks.investment.trade.RealizedProfitSeries;
import dev.canverse.stocks.investment.valuation.HistoricalValuationSeries;
import jakarta.validation.Valid;
import java.time.LocalDate;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

@RestController
@RequiredArgsConstructor
@RequestMapping("/api/portfolios")
public class PortfolioController {
    private final PortfolioService portfolioService;
    private final PortfolioReportingService reports;

    @GetMapping
    public List<PortfolioSummary> listPortfolios() {
        return portfolioService.listActivePortfolios();
    }

    @GetMapping("/{portfolioId}")
    public PortfolioReport getPortfolio(@PathVariable String portfolioId) {
        return reports.getPortfolio(AuthenticationProvider.getUser().getId(), Long.parseLong(portfolioId));
    }

    @GetMapping("/{portfolioId}/realized-profit")
    public RealizedProfitSeries realizedPortfolioProfit(@PathVariable String portfolioId, @RequestParam String currency,
        @RequestParam(defaultValue = "YEAR") RealizedProfitSeries.Range range, @RequestParam(required = false) LocalDate anchor) {
        return reports.portfolioSeries(AuthenticationProvider.getUser().getId(), Long.parseLong(portfolioId), currency, range, anchor);
    }

    @GetMapping("/{portfolioId}/historical-valuation")
    public HistoricalValuationSeries historicalPortfolioValuation(@PathVariable String portfolioId, @RequestParam LocalDate from,
        @RequestParam LocalDate to, @RequestParam String currency) {
        return reports.portfolioHistoricalValuation(AuthenticationProvider.getUser().getId(), Long.parseLong(portfolioId), from, to,
            currency);
    }

    @PostMapping
    public void createPortfolio(@Valid @RequestBody CreatePortfolioRequest request) {
        portfolioService.createPortfolio(request.name().trim().replaceAll("\\s+", " "));
    }

    @ResponseStatus(HttpStatus.NO_CONTENT)
    @PostMapping("/{portfolioId}/archive")
    public void archivePortfolio(@PathVariable String portfolioId) {
        portfolioService.archivePortfolio(Long.parseLong(portfolioId));
    }
}
