package dev.canverse.stocks.rest.portfolio;

import dev.canverse.stocks.domain.entity.portfolio.Transaction;
import dev.canverse.stocks.service.portfolio.TradeService;
import dev.canverse.stocks.service.portfolio.model.TradeHistory;
import dev.canverse.stocks.service.portfolio.model.TradeRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

@RestController
@RequiredArgsConstructor
@RequestMapping("/api/portfolios/{portfolioId}/trades")
public class TradeController {
    private final TradeService tradeService;

    @GetMapping
    public TradeHistory fetchTrades(@PathVariable long portfolioId) {
        return tradeService.fetchTradeHistory(portfolioId);
    }

    @PostMapping("/buy")
    public void buy(@Valid @RequestBody TradeRequest req, @PathVariable long portfolioId) {
        tradeService.recordTrade(portfolioId, Transaction.Type.BUY, req);
    }

    @PostMapping("/sell")
    public void sell(@Valid @RequestBody TradeRequest req, @PathVariable long portfolioId) {
        tradeService.recordTrade(portfolioId, Transaction.Type.SELL, req);
    }

    @PostMapping("/undo/{holdingId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void undo(@PathVariable long holdingId, @PathVariable long portfolioId, @RequestParam String tradeId) {
        tradeService.undoLatestTrade(portfolioId, holdingId, tradeId);
    }
}
