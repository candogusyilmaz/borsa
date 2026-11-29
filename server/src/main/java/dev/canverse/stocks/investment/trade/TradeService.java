package dev.canverse.stocks.investment.trade;

import static dev.canverse.stocks.common.TransactionCallbacks.afterCommit;

import dev.canverse.stocks.common.BadRequestException;
import dev.canverse.stocks.common.NotFoundException;
import dev.canverse.stocks.currency.CurrencyRepository;
import dev.canverse.stocks.investment.portfolio.PortfolioAccess;
import dev.canverse.stocks.investment.position.Position;
import dev.canverse.stocks.investment.position.PositionRepository;
import dev.canverse.stocks.market.MarketCurrencyId;
import dev.canverse.stocks.market.MarketCurrencyRepository;
import dev.canverse.stocks.market.asset.AssetRepository;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Slf4j
@Service
@RequiredArgsConstructor
public class TradeService {
    private static final Comparator<Trade> EXECUTION_ORDER = Comparator.comparing(Trade::getExecutedAt)
        .thenComparing(Trade::getId, Comparator.nullsLast(Comparator.naturalOrder()));

    private final AssetRepository assetRepository;
    private final CurrencyRepository currencyRepository;
    private final PositionRepository positionRepository;
    private final TradeRepository tradeRepository;
    private final PortfolioAccess portfolioAccess;
    private final MarketCurrencyRepository marketCurrencyRepository;

    @Transactional
    public void recordTrade(long portfolioId, CreateTradeRequest req) {
        var portfolio = portfolioAccess.lockActivePortfolio(portfolioId);
        var type = req.type();
        if (req.commission() != null && req.commission().signum() != 0) {
            throw new BadRequestException("Commissions are not supported.");
        }
        if (req.executedAt().isAfter(Instant.now())) {
            throw new BadRequestException("An executed trade cannot be dated in the future.");
        }

        long assetId = Long.parseLong(req.assetId());
        var asset = assetRepository.findById(assetId)
            .orElseThrow(() -> new NotFoundException(String.format("Asset %s not found.", req.assetId())));

        if (!currencyRepository.existsByCode(req.currencyCode())
            || !marketCurrencyRepository.existsById(new MarketCurrencyId(asset.getMarket().getId(), req.currencyCode()))) {
            throw new BadRequestException("This currency is not supported for the asset.");
        }

        var position = positionRepository.findByPortfolioIdAndAssetIdAndCurrencyCode(portfolioId, assetId, req.currencyCode())
            .orElseGet(() -> {
                if (type == Trade.Type.SELL) {
                    throw new NotFoundException("No position found for this asset and currency.");
                }
                return positionRepository.save(new Position(portfolio, asset, req.currencyCode()));
            });

        var trades = loadTrades(position);
        // Use PostgreSQL's timestamp precision before ordering. A new trade follows existing trades tied at this instant.
        var trade = new Trade(position, type, new BigDecimal(req.quantity()), new BigDecimal(req.price()),
            req.executedAt().truncatedTo(ChronoUnit.MICROS));
        trade.getMetadata().setNotes(req.notes());
        trade.getMetadata().setTags(req.tags());
        trades.add(trade);
        reconstruct(position, trades);
        tradeRepository.save(trade);

        afterCommit(() -> log.atInfo()
            .addKeyValue("event", "trade_created")
            .addKeyValue("tradeType", type.name())
            .addKeyValue("portfolioId", portfolioId)
            .addKeyValue("assetId", assetId)
            .addKeyValue("currencyCode", req.currencyCode())
            .log("Trade created"));
    }

    @Transactional
    public void undoLatestTrade(long portfolioId, long tradeId) {
        portfolioAccess.lockActivePortfolio(portfolioId);
        var selectedTrade = tradeRepository.findByIdAndPositionPortfolioId(tradeId, portfolioId)
            .orElseThrow(() -> new NotFoundException("Trade not found in this portfolio."));
        var position = selectedTrade.getPosition();
        var positionId = position.getId();
        var trades = loadTrades(position);
        var latest = trades.stream().max(Comparator.comparing(Trade::getId)).orElseThrow(() -> new NotFoundException("No trade to undo."));
        if (!latest.getId().equals(tradeId)) {
            throw new BadRequestException("Only the latest recorded trade can be undone.");
        }

        trades.remove(latest);
        reconstruct(position, trades);
        tradeRepository.delete(latest);

        afterCommit(() -> log.atInfo()
            .addKeyValue("event", "trade_deleted")
            .addKeyValue("portfolioId", portfolioId)
            .addKeyValue("positionId", positionId)
            .log("Latest trade undone"));
    }

    private ArrayList<Trade> loadTrades(Position position) {
        var trades = new ArrayList<>(tradeRepository.findAllByPositionId(position.getId()));
        if (trades.isEmpty() && (position.getQuantity().signum() != 0 || position.getCostBasis().signum() != 0)) {
            throw new BadRequestException("This position has a balance without recorded trades and requires reconciliation.");
        }
        return trades;
    }

    private static void reconstruct(Position position, List<Trade> trades) {
        trades.sort(EXECUTION_ORDER);
        var balance = PositionCalculator.Balance.EMPTY;
        for (var trade : trades) {
            if (trade.getCommission().signum() != 0) {
                throw new BadRequestException("This position contains a trade with commission and requires reconciliation.");
            }
            var result = PositionCalculator.apply(balance, trade.getType(), trade.getQuantity(), trade.getPrice());
            trade.updateProjection(result);
            balance = result.balance();
        }
        position.updateBalance(balance);
    }
}
