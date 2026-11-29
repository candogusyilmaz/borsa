package dev.canverse.stocks.investment.portfolio;

import jakarta.validation.Valid;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

@RestController
@RequiredArgsConstructor
@RequestMapping("/api/portfolios")
public class PortfolioController {
    private final PortfolioService portfolioService;

    @GetMapping
    public List<PortfolioSummary> listPortfolios() {
        return portfolioService.listActivePortfolios();
    }

    @PostMapping
    public void createPortfolio(@Valid @RequestBody CreatePortfolioRequest request) {
        portfolioService.createPortfolio(request.name().trim().replaceAll("\\s+", " "));
    }

    @ResponseStatus(HttpStatus.NO_CONTENT)
    @PostMapping("/{portfolioId}/archive")
    public void archivePortfolio(@PathVariable long portfolioId) {
        portfolioService.archivePortfolio(portfolioId);
    }
}
