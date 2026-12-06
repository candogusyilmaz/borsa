package dev.canverse.stocks.investment.trade;

import static dev.canverse.stocks.common.TransactionCallbacks.afterCommit;

import dev.canverse.stocks.common.BadRequestException;
import dev.canverse.stocks.common.NotFoundException;
import dev.canverse.stocks.investment.action.CorporateActionRepository;
import dev.canverse.stocks.investment.action.PositionSplitAdjustment;
import dev.canverse.stocks.investment.portfolio.PortfolioAccess;
import dev.canverse.stocks.investment.position.Position;
import dev.canverse.stocks.investment.position.PositionRepository;
import dev.canverse.stocks.market.asset.Asset;
import dev.canverse.stocks.market.asset.AssetRepository;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Slf4j
@Service
@RequiredArgsConstructor
public class TradeService {
    private final AssetRepository assetRepository;
    private final PositionRepository positionRepository;
    private final TradeRepository tradeRepository;
    private final CorporateActionRepository corporateActions;
    private final PortfolioAccess portfolioAccess;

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

        var execution = req.executedAt().truncatedTo(ChronoUnit.MICROS);
        var position = positionRepository.findByPortfolioIdAndAssetIdAndCurrencyCode(portfolioId, assetId, req.currencyCode()).orElse(null);
        if (position == null && type == Trade.Type.SELL) {
            throw new NotFoundException("No position found for this asset and currency.");
        }

        var trades = position == null ? new ArrayList<Trade>() : loadTrades(position);
        var adjustments = position == null
            ? List.<PositionSplitAdjustment>of()
            : corporateActions.findAdjustmentsByPositionId(position.getId());
        if (type == Trade.Type.BUY && !permitsBuy(asset, req.currencyCode(), execution) && !insideRecordedHistory(trades, execution)) {
            throw new BadRequestException("This listing is unavailable for new buys in that currency and on that date.");
        }
        if (position == null) {
            position = positionRepository.save(new Position(portfolio, asset, req.currencyCode()));
        }

        // Use PostgreSQL's timestamp precision before ordering. A new trade follows existing trades tied at this instant.
        var trade = new Trade(position, type, new BigDecimal(req.quantity()), new BigDecimal(req.price()), execution);
        trade.getMetadata().setNotes(req.notes());
        trade.getMetadata().setTags(req.tags());
        trades.add(trade);
        PositionReplay.reconstruct(position, trades, adjustments);
        tradeRepository.save(trade);

        afterCommit(() -> log.atInfo()
            .addKeyValue("event", "trade_created")
            .addKeyValue("tradeType", type.name())
            .addKeyValue("portfolioId", portfolioId)
            .addKeyValue("assetId", assetId)
            .addKeyValue("currencyCode", req.currencyCode())
            .log("Trade created"));
    }

    private boolean permitsBuy(Asset asset, String currency, Instant execution) {
        if (!Boolean.TRUE.equals(asset.getNewEntryEnabled()) || !asset.isActive() || !asset.getMarket().isActive()
            || !currency.equals(asset.getQuoteCurrencyCode())) {
            return false;
        }
        var date = execution.atZone(ZoneId.of(asset.getMarket().getTimezone())).toLocalDate();
        return (asset.getListedFrom() == null || !date.isBefore(asset.getListedFrom()))
            && (asset.getListedUntil() == null || date.isBefore(asset.getListedUntil()));
    }

    private static boolean insideRecordedHistory(List<Trade> trades, Instant execution) {
        // Restrict legacy corrections to the recorded interval of this exact, owned position.
        return trades.stream().anyMatch(trade -> !trade.getExecutedAt().isAfter(execution))
            && trades.stream().anyMatch(trade -> !trade.getExecutedAt().isBefore(execution));
    }

    @Transactional
    public void undoLatestTrade(long portfolioId, long tradeId) {
        portfolioAccess.lockActivePortfolio(portfolioId);
        var selectedTrade = tradeRepository.findByIdAndPositionPortfolioId(tradeId, portfolioId)
            .orElseThrow(() -> new NotFoundException("Trade not found in this portfolio."));
        var position = selectedTrade.getPosition();
        var positionId = position.getId();
        var trades = loadTrades(position);
        if (trades.stream().anyMatch(trade -> trade.getId() > tradeId)) {
            throw new BadRequestException("Only the latest recorded trade can be undone.");
        }

        trades.remove(selectedTrade);
        PositionReplay.reconstruct(position, trades, corporateActions.findAdjustmentsByPositionId(positionId));
        tradeRepository.delete(selectedTrade);

        afterCommit(() -> log.atInfo()
            .addKeyValue("event", "trade_deleted")
            .addKeyValue("portfolioId", portfolioId)
            .addKeyValue("positionId", positionId)
            .log("Latest trade undone"));
    }

    private ArrayList<Trade> loadTrades(Position position) {
        var trades = new ArrayList<>(tradeRepository.findAllByPositionId(position.getId()));
        PositionReplay.requireRecordedBalance(trades, position.getQuantity(), position.getCostBasis());
        return trades;
    }
}
