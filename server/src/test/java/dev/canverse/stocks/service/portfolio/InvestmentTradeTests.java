package dev.canverse.stocks.service.portfolio;

import static dev.canverse.stocks.domain.entity.portfolio.Transaction.Type.BUY;
import static dev.canverse.stocks.domain.entity.portfolio.Transaction.Type.SELL;
import static org.assertj.core.api.Assertions.*;

import dev.canverse.stocks.domain.entity.account.User;
import dev.canverse.stocks.domain.entity.portfolio.Transaction;
import dev.canverse.stocks.domain.exception.BadRequestException;
import dev.canverse.stocks.domain.exception.NotFoundException;
import dev.canverse.stocks.service.dashboard.DashboardService;
import dev.canverse.stocks.service.portfolio.model.TradeRequest;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.transaction.support.TransactionTemplate;

@SpringBootTest
class InvestmentTradeTests {
    private static final Instant JAN_05 = Instant.parse("2024-01-05T12:00:00Z");
    private static final Instant JAN_10 = Instant.parse("2024-01-10T12:00:00Z");
    private static final Instant JAN_20 = Instant.parse("2024-01-20T12:00:00Z");

    @Autowired
    private JdbcTemplate jdbc;
    @Autowired
    private TradeService trades;
    @Autowired
    private PortfolioService portfolios;
    @Autowired
    private DashboardService dashboards;
    @Autowired
    private TransactionTemplate transaction;

    private final List<Long> userIds = new ArrayList<>();
    private final List<Long> portfolioIds = new ArrayList<>();
    private Long instrumentId;
    private Long marketId;
    private long owner;
    private long portfolioId;

    @BeforeEach
    void createFixtures() {
        owner = createUser();
        portfolioId = createPortfolio(owner);
        transaction.executeWithoutResult(status -> {
            var symbol = "IT-" + UUID.randomUUID();
            marketId = jdbc.queryForObject("""
                insert into instrument.markets (name, code, type, timezone, is_active, created_at, updated_at)
                values (?, ?, 'STOCK_EXCHANGE', 'UTC', true, now(), now()) returning id
                """, Long.class, symbol, symbol);
            jdbc.update("insert into instrument.market_currencies (market_id, currency_code) values (?, 'TRY')", marketId);
            instrumentId = jdbc.queryForObject("""
                insert into instrument.instruments (name, symbol, type, market_id, is_active, created_at, updated_at)
                values (?, ?, 'STOCK', ?, true, now(), now()) returning id
                """, Long.class, symbol, symbol, marketId);
            jdbc.update("insert into instrument.stock_instruments (instrument_id) values (?)", instrumentId);
        });
        authenticate(owner);
    }

    @AfterEach
    void deleteFixtures() {
        SecurityContextHolder.clearContext();
        transaction.executeWithoutResult(status -> deleteDatabaseFixtures());
    }

    private void deleteDatabaseFixtures() {
        for (var id : portfolioIds) {
            jdbc.update("""
                delete from portfolio.transaction_performance tp using portfolio.transactions t, portfolio.positions p
                where tp.transaction_id = t.id and t.position_id = p.id and p.portfolio_id = ?
                """, id);
            jdbc.update(
                "delete from portfolio.transactions t using portfolio.positions p where t.position_id = p.id and p.portfolio_id = ?", id);
            jdbc.update("delete from portfolio.positions where portfolio_id = ?", id);
            jdbc.update("delete from portfolio.dashboard_portfolios where portfolio_id = ?", id);
            jdbc.update("delete from portfolio.portfolios where id = ?", id);
        }
        for (var id : userIds) {
            jdbc.update("delete from portfolio.dashboards where user_id = ?", id);
            jdbc.update("delete from account.users where id = ?", id);
        }
        if (instrumentId != null) {
            jdbc.update("delete from instrument.stock_instruments where instrument_id = ?", instrumentId);
            jdbc.update("delete from instrument.instruments where id = ?", instrumentId);
        }
        if (marketId != null) {
            jdbc.update("delete from instrument.market_currencies where market_id = ?", marketId);
            jdbc.update("delete from instrument.markets where id = ?", marketId);
        }
    }

    @Test
    void backdatedBuyRestatesSaleAndUndoRestoresThePriorResult() {
        trade(BUY, "10", "100", JAN_10);
        trade(SELL, "5", "110", JAN_20);
        assertBalance("5", "500");
        assertThat(profitAt(JAN_20)).isEqualByComparingTo("50");

        trade(BUY, "10", "50", JAN_05);
        assertBalance("15", "1125");
        assertThat(profitAt(JAN_20)).isEqualByComparingTo("175");
        var history = trades.fetchTradeHistory(portfolioId).trades();
        assertThat(history).filteredOn(item -> item.latest()).singleElement().satisfies(item -> assertThat(item.date()).isEqualTo(JAN_05));
        var latest = history.getFirst();
        trades.undoLatestTrade(portfolioId, positionId(), latest.id());
        assertBalance("5", "500");
        assertThat(profitAt(JAN_20)).isEqualByComparingTo("50");

        var sale = trades.fetchTradeHistory(portfolioId).trades().getFirst();
        trades.undoLatestTrade(portfolioId, positionId(), sale.id());
        assertBalance("10", "1000");
        assertThat(trades.fetchTradeHistory(portfolioId).trades()).singleElement()
            .satisfies(item -> assertThat(item.type()).isEqualTo(BUY));
    }

    @Test
    void historicalSellAndTiedExecutionsReplayInOrderWithStablePositionOnReopen() {
        trade(BUY, "10", "100", JAN_05);
        trade(BUY, "10", "200", JAN_20);
        trade(SELL, "5", "150", JAN_10);
        assertBalance("15", "2500");
        assertThat(profitAt(JAN_10)).isEqualByComparingTo("250");
        long holding = positionId();

        trade(SELL, "15.000", "200", JAN_20);
        assertBalance("0", "0");
        assertThat(profitAt(JAN_20)).isEqualByComparingTo("500");
        trade(BUY, "0.01", "0.0000001", JAN_20);
        assertThat(positionId()).isEqualTo(holding);
        assertBalance("0.01", "0.000000001");
        assertThat(trades.fetchActiveTrades(owner, holding)).singleElement()
            .satisfies(item -> assertThat(item.getQuantity()).isEqualByComparingTo("0.01"));
    }

    @Test
    void invalidBackdatedSellRollsBackEveryProjectionAndUnsupportedRequestsFail() {
        trade(BUY, "10", "100", JAN_05);
        trade(SELL, "8", "110", JAN_20);
        assertThatThrownBy(() -> trade(SELL, "3", "105", JAN_10)).isInstanceOf(IllegalArgumentException.class);
        assertBalance("2", "200");
        assertThat(profitAt(JAN_20)).isEqualByComparingTo("80");
        assertThat(trades.fetchTradeHistory(portfolioId).trades()).hasSize(2);

        assertThatThrownBy(() -> trades.recordTrade(portfolioId, BUY, request("1", "1", JAN_10, "TRY", BigDecimal.ONE)))
            .isInstanceOf(BadRequestException.class);
        assertThatThrownBy(() -> trades.recordTrade(portfolioId, BUY, request("1", "1", JAN_10, "USD", BigDecimal.ZERO)))
            .isInstanceOf(BadRequestException.class);
        assertThatThrownBy(() -> trade(BUY, "1", "1", Instant.now().plusSeconds(86400))).isInstanceOf(BadRequestException.class);
        assertThat(trades.fetchTradeHistory(portfolioId).trades()).hasSize(2);
    }

    @Test
    void sameInstrumentInTwoSupportedCurrenciesReplaysIndependently() {
        transaction.executeWithoutResult(
            status -> jdbc.update("insert into instrument.market_currencies (market_id, currency_code) values (?, 'USD')", marketId));
        trade(BUY, "2", "100", JAN_05);
        trades.recordTrade(portfolioId, BUY, request("3", "15", JAN_10, "USD", BigDecimal.ZERO));
        trades.recordTrade(portfolioId, SELL, request("1", "20", JAN_20, "USD", BigDecimal.ZERO));
        assertThat(jdbc.queryForList("""
            select currency_code || ':' || trim_scale(quantity) || ':' || trim_scale(total)
            from portfolio.positions where portfolio_id = ? order by currency_code
            """, String.class, portfolioId)).containsExactly("TRY:2:200", "USD:2:30");
    }

    @Test
    void undoRejectsWrongPortfolioStaleSelectionAndChronologicallyInvalidRemainder() {
        trade(BUY, "10", "100", JAN_05);
        var buy = trades.fetchTradeHistory(portfolioId).trades().getFirst();
        trade(SELL, "5", "110", JAN_20);
        var sale = trades.fetchTradeHistory(portfolioId).trades().getFirst();
        long holding = positionId();
        long otherPortfolio = createPortfolio(owner);
        assertThatThrownBy(() -> trades.undoLatestTrade(otherPortfolio, holding, sale.id())).isInstanceOf(NotFoundException.class);
        assertThatThrownBy(() -> trades.undoLatestTrade(portfolioId, holding, buy.id())).isInstanceOf(BadRequestException.class);

        // Model a legacy recording sequence in which the buy was recorded after the sale.
        long lastRecorded = transaction.execute(status -> {
            var lastId = jdbc.queryForObject(
                """
                    insert into portfolio.transactions (position_id, type, quantity, price, commission, action_date, updated_at, new_quantity, new_total)
                    select position_id, type, quantity, price, commission, action_date, now(), new_quantity, new_total
                    from portfolio.transactions where id = ? returning id
                    """,
                Long.class, Long.parseLong(buy.id()));
            jdbc.update("delete from portfolio.transactions where id = ?", Long.parseLong(buy.id()));
            return lastId;
        });
        assertThatThrownBy(() -> trades.undoLatestTrade(portfolioId, holding, Long.toString(lastRecorded)))
            .isInstanceOf(IllegalArgumentException.class);
        assertThat(trades.fetchTradeHistory(portfolioId).trades()).hasSize(2);
        assertBalance("5", "500");
        assertThat(profitAt(JAN_20)).isEqualByComparingTo("50");
    }

    @Test
    void concurrentTradesCannotCreateDuplicatePositionsOrOversell() throws Exception {
        assertThat(race(BUY, "1", JAN_05)).containsExactly(true, true);
        assertBalance("2", "200");
        assertThat(trades.fetchTradeHistory(portfolioId).trades()).hasSize(2);

        assertThat(race(SELL, "1.5", JAN_20)).containsExactlyInAnyOrder(true, false);
        assertBalance("0.5", "50");
        assertThat(trades.fetchTradeHistory(portfolioId).trades()).hasSize(3);

        assertThatThrownBy(() -> jdbc.update("""
            insert into portfolio.positions (portfolio_id, instrument_id, currency_code, quantity, total, created_at, updated_at)
            values (?, ?, 'TRY', 0, 0, now(), now())
            """, portfolioId, instrumentId)).isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void archivedAndCrossOwnerTradesCannotBeMutatedOrLeakedThroughADashboard() {
        trade(BUY, "1", "100", JAN_05);
        long holding = positionId();
        var id = trades.fetchTradeHistory(portfolioId).trades().getFirst().id();
        long otherOwner = createUser();
        long dashboard = transaction.execute(status -> {
            var dashboardId = jdbc.queryForObject("""
                insert into portfolio.dashboards (name, currency_id, is_default, user_id, created_at, updated_at)
                select 'Isolation', id, true, ?, now(), now() from public.currencies where code = 'TRY' returning id
                """, Long.class, otherOwner);
            jdbc.update("insert into portfolio.dashboard_portfolios (dashboard_id, portfolio_id, created_at) values (?, ?, now())",
                dashboardId, portfolioId);
            return dashboardId;
        });
        authenticate(otherOwner);
        assertThat(dashboards.getDashboardTransactions(dashboard)).isEmpty();
        assertThat(dashboards.getDashboard(dashboard).dailyChange().currentValue()).isNull();
        assertThat(trades.fetchActiveTrades(otherOwner, holding)).isEmpty();
        assertThatThrownBy(() -> trade(BUY, "1", "100", JAN_10)).isInstanceOf(NotFoundException.class);
        assertThatThrownBy(() -> trades.undoLatestTrade(portfolioId, holding, id)).isInstanceOf(NotFoundException.class);

        authenticate(owner);
        portfolios.archivePortfolio(portfolioId);
        assertThatThrownBy(() -> trade(BUY, "1", "100", JAN_10)).isInstanceOf(NotFoundException.class);
        assertThatThrownBy(() -> trade(SELL, "1", "100", JAN_10)).isInstanceOf(NotFoundException.class);
        assertThatThrownBy(() -> trades.undoLatestTrade(portfolioId, holding, id)).isInstanceOf(NotFoundException.class);
        assertBalance("1", "100");
    }

    private List<Boolean> race(Transaction.Type type, String quantity, Instant at) throws Exception {
        var ready = new CountDownLatch(2);
        var start = new CountDownLatch(1);
        Callable<Boolean> submit = () -> {
            authenticate(owner);
            ready.countDown();
            try {
                if (!start.await(10, TimeUnit.SECONDS)) {
                    throw new IllegalStateException("Concurrent trade test did not start");
                }
                trade(type, quantity, "100", at);
                return true;
            } catch (IllegalArgumentException e) {
                return false;
            } finally {
                SecurityContextHolder.clearContext();
            }
        };
        try (var executor = Executors.newFixedThreadPool(2)) {
            var first = executor.submit(submit);
            var second = executor.submit(submit);
            assertThat(ready.await(10, TimeUnit.SECONDS)).isTrue();
            start.countDown();
            return List.of(first.get(10, TimeUnit.SECONDS), second.get(10, TimeUnit.SECONDS));
        }
    }

    private long createUser() {
        var id = transaction.execute(status -> jdbc.queryForObject("""
            insert into account.users (email, password, is_enabled) values (?, 'unused', true) returning id
            """, Long.class, UUID.randomUUID() + "@example.test"));
        userIds.add(id);
        return id;
    }

    private long createPortfolio(long userId) {
        var id = transaction.execute(status -> jdbc.queryForObject("""
            insert into portfolio.portfolios (name, user_id, archived, created_at, updated_at)
            values ('Integration fixture', ?, false, now(), now()) returning id
            """, Long.class, userId));
        portfolioIds.add(id);
        return id;
    }

    private static void authenticate(long id) {
        var user = new User("fixture@example.test", "unused");
        user.setId(id);
        SecurityContextHolder.getContext().setAuthentication(UsernamePasswordAuthenticationToken.authenticated(user, null, List.of()));
    }

    private void trade(Transaction.Type type, String quantity, String price, Instant at) {
        trades.recordTrade(portfolioId, type, request(quantity, price, at, "TRY", BigDecimal.ZERO));
    }

    private TradeRequest request(String quantity, String price, Instant at, String currency, BigDecimal commission) {
        return new TradeRequest(instrumentId, currency, new BigDecimal(quantity), new BigDecimal(price), commission, at, "Test note",
            List.of("test-tag"));
    }

    private long positionId() {
        return jdbc.queryForObject("select id from portfolio.positions where portfolio_id = ?", Long.class, portfolioId);
    }

    private void assertBalance(String quantity, String basis) {
        jdbc.queryForObject("select quantity, total from portfolio.positions where portfolio_id = ?", (rs, index) -> {
            assertThat(rs.getBigDecimal("quantity")).isEqualByComparingTo(quantity);
            assertThat(rs.getBigDecimal("total")).isEqualByComparingTo(basis);
            return true;
        }, portfolioId);
    }

    private BigDecimal profitAt(Instant date) {
        return jdbc.queryForObject("""
            select tp.profit from portfolio.transaction_performance tp
            join portfolio.transactions t on t.id = tp.transaction_id
            where t.position_id = ? and t.action_date = ?
            """, BigDecimal.class, positionId(), java.sql.Timestamp.from(date));
    }
}
