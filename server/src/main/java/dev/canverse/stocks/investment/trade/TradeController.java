package dev.canverse.stocks.investment.trade;

import dev.canverse.stocks.account.auth.AuthenticationProvider;
import jakarta.validation.Valid;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

@RestController
@RequiredArgsConstructor
public class TradeController {
    private final TradeService tradeService;
    private final TradeViewRepository trades;

    @GetMapping("/api/trades")
    public List<TradeResponse> listTrades(@RequestParam(required = false) String portfolioId) {
        return trades.listTrades(AuthenticationProvider.getUser().getId(), portfolioId == null ? null : Long.valueOf(portfolioId));
    }

    @PostMapping("/api/portfolios/{portfolioId}/trades")
    @ResponseStatus(HttpStatus.CREATED)
    public void createTrade(@PathVariable String portfolioId, @Valid @RequestBody CreateTradeRequest request) {
        tradeService.recordTrade(Long.parseLong(portfolioId), request);
    }

    @PostMapping("/api/portfolios/{portfolioId}/trades/{tradeId}/undo")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void undoTrade(@PathVariable String portfolioId, @PathVariable String tradeId) {
        tradeService.undoLatestTrade(Long.parseLong(portfolioId), Long.parseLong(tradeId));
    }
}
