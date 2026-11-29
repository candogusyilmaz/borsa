package dev.canverse.stocks.investment.position;

import dev.canverse.stocks.account.auth.AuthenticationProvider;
import dev.canverse.stocks.investment.trade.TradeResponse;
import dev.canverse.stocks.investment.trade.TradeViewRepository;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

@RestController
@RequiredArgsConstructor
@RequestMapping("/api/positions")
public class PositionController {
    private final PositionViewRepository positions;
    private final TradeViewRepository trades;

    @GetMapping
    public List<PositionResponse> listPositions(@RequestParam(required = false) Long portfolioId) {
        return positions.listOpenPositions(AuthenticationProvider.getUser().getId(), portfolioId);
    }

    @GetMapping("/{positionId}/active-trades")
    public List<TradeResponse> listActiveTrades(@PathVariable long positionId) {
        return trades.listActiveTrades(AuthenticationProvider.getUser().getId(), positionId);
    }
}
