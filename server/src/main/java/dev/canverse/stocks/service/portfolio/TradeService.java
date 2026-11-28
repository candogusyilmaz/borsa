package dev.canverse.stocks.service.portfolio;

import static dev.canverse.stocks.service.common.TransactionCallbacks.afterCommit;

import dev.canverse.stocks.domain.entity.instrument.MarketCurrencyId;
import dev.canverse.stocks.domain.entity.portfolio.Position;
import dev.canverse.stocks.domain.entity.portfolio.PositionCalculator;
import dev.canverse.stocks.domain.entity.portfolio.Transaction;
import dev.canverse.stocks.domain.exception.BadRequestException;
import dev.canverse.stocks.domain.exception.NotFoundException;
import dev.canverse.stocks.repository.*;
import dev.canverse.stocks.service.portfolio.model.FetchTradesQuery;
import dev.canverse.stocks.service.portfolio.model.TradeHistory;
import dev.canverse.stocks.service.portfolio.model.TradeInfo;
import dev.canverse.stocks.service.portfolio.model.TradeRequest;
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
    private static final Comparator<Transaction> EXECUTION_ORDER = Comparator.comparing(Transaction::getActionDate)
        .thenComparing(Transaction::getId, Comparator.nullsLast(Comparator.naturalOrder()));

    private final InstrumentRepository instrumentRepository;
    private final CurrencyRepository currencyRepository;
    private final PositionRepository positionRepository;
    private final TradeRepository tradeRepository;
    private final PortfolioAccessValidator portfolioAccessValidator;
    private final MarketCurrencyRepository marketCurrencyRepository;

    private final TradeMapper tradeMapper;

    @Transactional
    public void recordTrade(long portfolioId, Transaction.Type type, TradeRequest req) {
        var portfolio = portfolioAccessValidator.lockForMutation(portfolioId);
        if (req.commission() != null && req.commission().signum() != 0) {
            throw new BadRequestException("Commissions are not supported.");
        }
        if (req.actionDate().isAfter(Instant.now())) {
            throw new BadRequestException("An executed trade cannot be dated in the future.");
        }

        var instrument = instrumentRepository.findById(req.stockId())
            .orElseThrow(() -> new NotFoundException(String.format("No instrument found for stock id %s", req.stockId())));

        if (!currencyRepository.existsByCode(req.currencyCode())
            || !marketCurrencyRepository.existsById(new MarketCurrencyId(instrument.getMarket().getId(), req.currencyCode()))) {
            throw new BadRequestException("This currency is not supported for the instrument.");
        }

        var position = positionRepository.findBy(portfolio.getUser().getId(), portfolioId, req.stockId(), req.currencyCode())
            .orElseGet(() -> {
                if (type == Transaction.Type.SELL) {
                    throw new NotFoundException("No position found for this instrument and currency.");
                }
                return positionRepository.save(new Position(portfolio, instrument, req.currencyCode()));
            });

        var trades = loadTrades(position);
        // Use PostgreSQL's timestamp precision before ordering. A new trade follows existing trades tied at this instant.
        var trade = new Transaction(position, type, req.quantity(), req.price(), req.actionDate().truncatedTo(ChronoUnit.MICROS));
        trade.getMetadata().setNotes(req.notes());
        trade.getMetadata().setTags(req.tags());
        trades.add(trade);
        reconstruct(position, trades);
        tradeRepository.save(trade);

        afterCommit(() -> log.atInfo()
            .addKeyValue("event", "trade_created")
            .addKeyValue("tradeType", type.name())
            .addKeyValue("portfolioId", portfolioId)
            .addKeyValue("instrumentId", req.stockId())
            .addKeyValue("currencyCode", req.currencyCode())
            .log("Trade created"));
    }

    @Transactional
    public void undoLatestTrade(long portfolioId, long positionId, String tradeId) {
        portfolioAccessValidator.lockForMutation(portfolioId);
        var position = positionRepository.findByIdAndPortfolioId(positionId, portfolioId)
            .orElseThrow(() -> new NotFoundException("Position not found in this portfolio."));
        var trades = loadTrades(position);
        var latest = trades.stream()
            .max(Comparator.comparing(Transaction::getId))
            .orElseThrow(() -> new NotFoundException("No trade to undo."));
        if (!latest.getId().toString().equals(tradeId)) {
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

    private ArrayList<Transaction> loadTrades(Position position) {
        var trades = new ArrayList<>(tradeRepository.findAllByPositionId(position.getId()));
        if (trades.isEmpty() && (position.getQuantity().signum() != 0 || position.getTotal().signum() != 0)) {
            throw new BadRequestException("This position has a balance without recorded trades and requires reconciliation.");
        }
        return trades;
    }

    private static void reconstruct(Position position, List<Transaction> trades) {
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

    public TradeHistory fetchTradeHistory(long portfolioId) {
        portfolioAccessValidator.validateAccess(portfolioId);

        return tradeRepository.fetchTradeHistory(portfolioId);
    }

    public List<TradeInfo> fetchTrades(Long userId, FetchTradesQuery query) {
        return tradeMapper.fetchTrades(userId, query);
    }

    public List<TradeInfo> fetchActiveTrades(Long userId, Long positionId) {
        return tradeMapper.fetchActiveTrades(userId, positionId);
    }
}
