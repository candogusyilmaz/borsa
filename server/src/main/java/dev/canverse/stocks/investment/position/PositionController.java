package dev.canverse.stocks.investment.position;

import dev.canverse.stocks.account.auth.AuthenticationProvider;
import dev.canverse.stocks.investment.portfolio.PortfolioReportingService;
import dev.canverse.stocks.investment.portfolio.PortfolioReportingService.PositionsReport;
import dev.canverse.stocks.investment.trade.TradeResponse;
import dev.canverse.stocks.investment.trade.TradeViewRepository;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

@RestController
@RequiredArgsConstructor
@RequestMapping("/api/positions")
public class PositionController {
    private final PortfolioReportingService reports;
    private final TradeViewRepository trades;

    @GetMapping
    public PositionsReport listPositions(@RequestParam(required = false) String portfolioId) {
        return reports.listOpenPositions(AuthenticationProvider.getUser().getId(), portfolioId == null ? null : Long.valueOf(portfolioId));
    }

    @GetMapping("/{positionId}/active-trades")
    public List<TradeResponse> listActiveTrades(@PathVariable String positionId) {
        return trades.listActiveTrades(AuthenticationProvider.getUser().getId(), Long.parseLong(positionId));
    }
}
