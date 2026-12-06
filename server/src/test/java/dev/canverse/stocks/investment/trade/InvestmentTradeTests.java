package dev.canverse.stocks.investment.trade;

import static dev.canverse.stocks.investment.trade.Trade.Type.BUY;
import static dev.canverse.stocks.investment.trade.Trade.Type.SELL;
import static org.assertj.core.api.Assertions.*;

import dev.canverse.stocks.account.user.User;
import dev.canverse.stocks.common.BadRequestException;
import dev.canverse.stocks.common.NotFoundException;
import dev.canverse.stocks.investment.dashboard.CreateDashboardRequest;
import dev.canverse.stocks.investment.dashboard.DashboardService;
import dev.canverse.stocks.investment.portfolio.PortfolioReportingService;
import dev.canverse.stocks.investment.portfolio.PortfolioService;
import dev.canverse.stocks.investment.position.SessionProfit;
import dev.canverse.stocks.investment.position.SessionProfitReader;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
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
    private TradeViewRepository tradeViews;
    @Autowired
    private PortfolioService portfolios;
    @Autowired
    private DashboardService dashboards;
    @Autowired
    private PortfolioReportingService reports;
    @Autowired
    private SessionProfitReader sessionProfit;
    @Autowired
    private TransactionTemplate transaction;

    private final List<Long> userIds = new ArrayList<>();
    private final List<Long> portfolioIds = new ArrayList<>();
    private Long assetId;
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
                insert into market.markets (name, code, type, timezone, is_active, created_at, updated_at)
                values (?, ?, 'STOCK_EXCHANGE', 'UTC', true, now(), now()) returning id
                """, Long.class, symbol, symbol);
            assetId = jdbc.queryForObject(
                """
                    insert into market.assets (name, symbol, type, market_id, is_active, quote_currency_code, new_entry_enabled, created_at, updated_at)
                    values (?, ?, 'STOCK', ?, true, 'TRY', true, now(), now()) returning id
                    """,
                Long.class, symbol, symbol, marketId);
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
            jdbc.update("delete from investment.trades t using investment.positions p where t.position_id = p.id and p.portfolio_id = ?",
                id);
            jdbc.update("delete from investment.positions where portfolio_id = ?", id);
            jdbc.update("delete from investment.dashboard_portfolios where portfolio_id = ?", id);
            jdbc.update("delete from investment.portfolios where id = ?", id);
        }
        for (var id : userIds) {
            jdbc.update("delete from investment.dashboards where user_id = ?", id);
            jdbc.update("delete from account.users where id = ?", id);
        }
        if (assetId != null) {
            jdbc.update("delete from market.asset_quotes where asset_id = ?", assetId);
            jdbc.update("delete from market.assets where id = ?", assetId);
        }
        if (marketId != null) {
            jdbc.update("delete from market.market_currencies where market_id = ?", marketId);
            jdbc.update("delete from market.markets where id = ?", marketId);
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
        assertReport("15", "1125", "175");
        var history = tradeViews.listTrades(owner, portfolioId);
        assertThat(history).filteredOn(item -> item.latestRecorded())
            .singleElement()
            .satisfies(item -> assertThat(item.executedAt()).isEqualTo(JAN_05));
        var latest = history.stream().filter(TradeResponse::latestRecorded).findFirst().orElseThrow();
        trades.undoLatestTrade(portfolioId, Long.parseLong(latest.id()));
        assertBalance("5", "500");
        assertThat(profitAt(JAN_20)).isEqualByComparingTo("50");
        assertReport("5", "500", "50");

        var sale = tradeViews.listTrades(owner, portfolioId).getFirst();
        trades.undoLatestTrade(portfolioId, Long.parseLong(sale.id()));
        assertBalance("10", "1000");
        assertThat(tradeViews.listTrades(owner, portfolioId)).singleElement().satisfies(item -> assertThat(item.type()).isEqualTo(BUY));
    }

    private void assertReport(String quantity, String basis, String profit) {
        var report = reports.getPortfolio(owner, portfolioId);
        assertThat(report.valuations().getFirst().remainingCostBasis()).isEqualByComparingTo(basis);
        assertThat(report.profitByCurrency().getFirst().lifetimeRealized().profit()).isEqualByComparingTo(profit);
        assertThat(reports.listOpenPositions(owner, portfolioId).positions().getFirst().quantity()).isEqualByComparingTo(quantity);
    }

    @Test
    void reportsClosedCurrencyMissingSaleAndFxWithoutInventingTotals() {
        long empty = createPortfolio(owner);
        assertThat(reports.getPortfolio(owner, empty).valuations()).isEmpty();
        transaction.executeWithoutResult(status -> {
            jdbc.update("""
                insert into market.asset_quotes(asset_id, currency_code, last, updated_at)
                values (?, 'TRY', 120, now()), (?, 'USD', 25, now())
                """, assetId, assetId);
        });
        trade(BUY, "2", "100", JAN_05);
        trade(SELL, "1", "110", JAN_10);
        seedLegacyUsdPosition();
        var summary = reports.getPortfolio(owner, portfolioId);
        assertThat(summary.valuations()).extracting(v -> v.currencyCode()).containsExactly("TRY", "USD");
        assertThat(summary.valuations().getFirst().pricedMarketValue()).isEqualByComparingTo("120");
        assertThat(summary.valuations().getLast().pricedMarketValue()).isEqualByComparingTo("75");
        assertThat(summary.profitByCurrency().getFirst().lifetimeInvestmentProfit()).isEqualByComparingTo("30");
        var tryCurrency = jdbc.queryForObject("select id from public.currencies where code='TRY'", String.class);
        dashboards.create(new CreateDashboardRequest("Coverage", tryCurrency, List.of(Long.toString(portfolioId), Long.toString(empty))));
        long dashboardId = Long.parseLong(dashboards.listDashboards().getFirst().id());
        var dashboard = dashboards.getDashboard(dashboardId);
        assertThat(dashboard.linkedPortfolios()).hasSize(2);
        assertThat(dashboard.linkedPortfolios().getLast().valuation().pricedMarketValue()).isEqualByComparingTo("0");
        assertThat(dashboard.valuation().pricedMarketValue()).isEqualByComparingTo("120");
        assertThat(dashboard.valuation().valuedPositionCount()).isEqualTo(1);
        assertThat(dashboard.valuation().openPositionCount()).isEqualTo(2);
        assertThat(dashboard.sales().saleCount()).isEqualTo(1);
        assertThat(dashboard.sales().winRatePercentage()).isEqualByComparingTo("100");
        assertThat(dashboard.valuation().remainingCostBasis()).isNull();
        assertThat(dashboard.valuation().unrealizedProfit()).isNull();
        assertThat(dashboard.topPositions()).isEmpty();
        transaction.executeWithoutResult(status -> {
            jdbc.update("""
                with batch as (
                    insert into market.data_import_batches
                        (dataset, source, source_scope, source_ref, source_sha256, retrieved_at, first_date, last_date, mapping_revision)
                    values ('FX_FIXINGS', 'ECB', 'EUR', 'test', repeat('0',64), now(), current_date - 7, current_date + 1, 'test')
                    returning id
                ), fixings as (
                    insert into public.fx_daily_fixings (fixing_date, import_batch_id)
                    select current_date + offset_days, id from batch cross join generate_series(-7,1) offsets(offset_days)
                    returning fixing_date
                )
                insert into public.fx_daily_rates (fixing_date, currency_code, rate_per_eur)
                select fixing_date, code, rate from fixings cross join (values ('USD',1.25),('TRY',50)) as pair(code,rate)
                """);
            var converted = dashboards.getDashboard(dashboardId);
            assertThat(converted.valuation().pricedMarketValue()).isEqualByComparingTo("3120");
            assertThat(converted.valuation().remainingCostBasis()).isEqualByComparingTo("1900");
            assertThat(converted.valuation().unrealizedProfit()).isEqualByComparingTo("1220");
            assertThat(converted.valuation().fxRateDate()).isNotNull();
            assertThat(converted.topPositions()).hasSize(2);
            status.setRollbackOnly();
        });
        trades.recordTrade(portfolioId, request(SELL, "3", "20", JAN_20, "USD", BigDecimal.ZERO));
        var closedCurrency = reports.getPortfolio(owner, portfolioId);
        assertThat(closedCurrency.valuations().getLast().openPositionCount()).isZero();
        assertThat(closedCurrency.profitByCurrency().getLast().lifetimeInvestmentProfit()).isEqualByComparingTo("15");

        trade(SELL, "1", "90", JAN_20);
        var saleResults = dashboards.getDashboard(dashboardId).sales();
        assertThat(saleResults.saleCount()).isEqualTo(3);
        assertThat(saleResults.profitableSaleCount()).isEqualTo(2);
        assertThat(saleResults.winRatePercentage()).isEqualByComparingTo("66.666666666666666667");
        transaction.executeWithoutResult(status -> jdbc.update(
            """
                update investment.trades t set realized_profit=null, realized_return_percentage=null, performance_category=null, performance_created_at=null
                from investment.positions pos where t.position_id=pos.id and pos.asset_id=? and pos.currency_code='TRY'
                and t.type='SELL' and t.price=110
                """,
            assetId));
        var series = reports.portfolioSeries(owner, portfolioId, "TRY", RealizedProfitSeries.Range.YEAR, LocalDate.parse("2024-01-01"));
        assertThat(series.total().saleCount()).isEqualTo(2);
        assertThat(series.total().coveredSaleCount()).isEqualTo(1);
        assertThat(series.points().getFirst().profit()).isNull();
        assertThat(series.points().get(1).profit()).isEqualByComparingTo("0");
        assertThat(series.points().get(1).cumulativeProfit()).isNull();
        assertThat(reports.getPortfolio(owner, portfolioId).profitByCurrency().getFirst().lifetimeInvestmentProfit()).isNull();
        assertThat(dashboards.getDashboard(dashboardId).sales().winRatePercentage()).isNull();
    }

    @Test
    void verifiesSessionBoundaryClosedExposureAndPostQuoteTradeAgainstQualifiedFixtureMarks() {
        var market = jdbc.queryForObject("select code from market.markets where id = ?", String.class, marketId);
        var window = new SessionProfit.Window(market, LocalDate.parse("2024-01-20"), JAN_05, JAN_20);
        trade(BUY, "10", "96.41", JAN_05);
        trade(SELL, "10", "101", JAN_20);
        var openingOnly = Map.of(assetId.toString(), new SessionProfitReader.Marks(new BigDecimal("100"), null, null));
        var closed = sessionProfit.read(owner, List.of(portfolioId), "TRY", window, openingOnly);
        assertThat(closed.values()).singleElement().satisfies(profit -> {
            assertThat(profit.sessionProfit()).isEqualByComparingTo("10");
            assertThat(profit.committedCapital()).isEqualByComparingTo("1000");
        });
        trade(BUY, "5", "101", JAN_20);
        var olderMark = Map.of(assetId.toString(),
            new SessionProfitReader.Marks(new BigDecimal("100"), new BigDecimal("102"), JAN_20.minusSeconds(1)));
        assertThat(sessionProfit.read(owner, List.of(portfolioId), "TRY", window, olderMark).get(Long.toString(positionId()))).isNull();
        var endMark = Map.of(assetId.toString(), new SessionProfitReader.Marks(new BigDecimal("100"), new BigDecimal("102"), JAN_20));
        var reopened = sessionProfit.read(owner, List.of(portfolioId), "TRY", window, endMark);
        assertThat(reopened.values()).singleElement().satisfies(profit -> assertThat(profit.sessionProfit()).isEqualByComparingTo("15"));
        assertThat(sessionProfit.read(createUser(), List.of(portfolioId), "TRY", window, endMark)).isEmpty();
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
        assertThat(tradeViews.listActiveTrades(owner, holding)).singleElement()
            .satisfies(item -> assertThat(item.quantity()).isEqualByComparingTo("0.01"));
    }

    @Test
    void invalidBackdatedSellRollsBackEveryProjectionAndUnsupportedRequestsFail() {
        trade(BUY, "10", "100", JAN_05);
        trade(SELL, "8", "110", JAN_20);
        assertThatThrownBy(() -> trade(SELL, "3", "105", JAN_10)).isInstanceOf(IllegalArgumentException.class);
        assertBalance("2", "200");
        assertThat(profitAt(JAN_20)).isEqualByComparingTo("80");
        assertThat(tradeViews.listTrades(owner, portfolioId)).hasSize(2);

        assertThatThrownBy(() -> trades.recordTrade(portfolioId, request(BUY, "1", "1", JAN_10, "TRY", BigDecimal.ONE)))
            .isInstanceOf(BadRequestException.class);
        assertThatThrownBy(() -> trades.recordTrade(portfolioId, request(BUY, "1", "1", JAN_10, "USD", BigDecimal.ZERO)))
            .isInstanceOf(BadRequestException.class);
        assertThatThrownBy(() -> trade(BUY, "1", "1", Instant.now().plusSeconds(86400))).isInstanceOf(BadRequestException.class);
        assertThat(tradeViews.listTrades(owner, portfolioId)).hasSize(2);
    }

    @Test
    void aLegacyExecutionCurrencyRemainsSellableAfterCatalogCutover() {
        trade(BUY, "2", "100", JAN_05);
        seedLegacyUsdPosition();
        transaction.executeWithoutResult(status -> jdbc.update("""
            insert into market.asset_quotes(asset_id, currency_code, last, updated_at)
            values (?, 'TRY', 120, current_timestamp at time zone 'UTC')
            """, assetId));
        var groups = reports.getPortfolio(owner, portfolioId).valuations();
        assertThat(groups.getFirst().pricedMarketValue()).isEqualByComparingTo("240");
        assertThat(groups.getLast().currencyCode()).isEqualTo("USD");
        assertThat(groups.getLast().pricedMarketValue()).isNull();
        assertThatThrownBy(() -> trades.recordTrade(portfolioId, request(BUY, "1", "15", JAN_20, "USD", BigDecimal.ZERO)))
            .isInstanceOf(BadRequestException.class);
        trades.recordTrade(portfolioId, request(SELL, "1", "20", JAN_20, "USD", BigDecimal.ZERO));
        assertThat(jdbc.queryForList("""
            select currency_code || ':' || trim_scale(quantity) || ':' || trim_scale(cost_basis)
            from investment.positions where portfolio_id = ? order by currency_code
            """, String.class, portfolioId)).containsExactly("TRY:2:200", "USD:2:30");
    }

    private void seedLegacyUsdPosition() {
        transaction.executeWithoutResult(status -> {
            var legacyPosition = jdbc.queryForObject("""
                insert into investment.positions (portfolio_id, asset_id, currency_code, quantity, cost_basis, created_at, updated_at)
                values (?, ?, 'USD', 3, 45, now(), now()) returning id
                """, Long.class, portfolioId, assetId);
            jdbc.update("""
                insert into investment.trades (position_id, type, quantity, price, commission, executed_at, updated_at,
                                                post_trade_quantity, post_trade_cost_basis)
                values (?, 'BUY', 3, 15, 0, ?::timestamptz, now(), 3, 45)
                """, legacyPosition, JAN_10.toString());
        });
    }

    @Test
    void undoRejectsWrongPortfolioStaleSelectionAndChronologicallyInvalidRemainder() {
        trade(BUY, "10", "100", JAN_05);
        var buy = tradeViews.listTrades(owner, portfolioId).getFirst();
        trade(SELL, "5", "110", JAN_20);
        var sale = tradeViews.listTrades(owner, portfolioId).getFirst();
        long holding = positionId();
        long otherPortfolio = createPortfolio(owner);
        assertThatThrownBy(() -> trades.undoLatestTrade(otherPortfolio, Long.parseLong(sale.id()))).isInstanceOf(NotFoundException.class);
        assertThatThrownBy(() -> trades.undoLatestTrade(portfolioId, Long.parseLong(buy.id()))).isInstanceOf(BadRequestException.class);

        // Model a legacy recording sequence in which the buy was recorded after the sale.
        long lastRecorded = transaction.execute(status -> {
            var lastId = jdbc.queryForObject(
                """
                    insert into investment.trades (position_id, type, quantity, price, commission, executed_at, updated_at, post_trade_quantity, post_trade_cost_basis)
                    select position_id, type, quantity, price, commission, executed_at, now(), post_trade_quantity, post_trade_cost_basis
                    from investment.trades where id = ? returning id
                    """,
                Long.class, Long.parseLong(buy.id()));
            jdbc.update("delete from investment.trades where id = ?", Long.parseLong(buy.id()));
            return lastId;
        });
        assertThatThrownBy(() -> trades.undoLatestTrade(portfolioId, lastRecorded)).isInstanceOf(IllegalArgumentException.class);
        assertThat(tradeViews.listTrades(owner, portfolioId)).hasSize(2);
        assertBalance("5", "500");
        assertThat(profitAt(JAN_20)).isEqualByComparingTo("50");
    }

    @Test
    void concurrentTradesCannotCreateDuplicatePositionsOrOversell() throws Exception {
        assertThat(race(BUY, "1", JAN_05)).containsExactly(true, true);
        assertBalance("2", "200");
        assertThat(tradeViews.listTrades(owner, portfolioId)).hasSize(2);

        assertThat(race(SELL, "1.5", JAN_20)).containsExactlyInAnyOrder(true, false);
        assertBalance("0.5", "50");
        assertThat(tradeViews.listTrades(owner, portfolioId)).hasSize(3);

        assertThatThrownBy(() -> jdbc.update("""
            insert into investment.positions (portfolio_id, asset_id, currency_code, quantity, cost_basis, created_at, updated_at)
            values (?, ?, 'TRY', 0, 0, now(), now())
            """, portfolioId, assetId)).isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void archivedAndCrossOwnerTradesCannotBeMutatedOrLeakedThroughADashboard() {
        trade(BUY, "1", "100", JAN_05);
        long holding = positionId();
        var id = tradeViews.listTrades(owner, portfolioId).getFirst().id();
        long otherOwner = createUser();
        long dashboard = transaction.execute(status -> {
            var dashboardId = jdbc.queryForObject("""
                insert into investment.dashboards (name, currency_id, is_default, user_id, created_at, updated_at)
                select 'Isolation', id, true, ?, now(), now() from public.currencies where code = 'TRY' returning id
                """, Long.class, otherOwner);
            jdbc.update("insert into investment.dashboard_portfolios (dashboard_id, portfolio_id, created_at) values (?, ?, now())",
                dashboardId, portfolioId);
            return dashboardId;
        });
        authenticate(otherOwner);
        assertThat(dashboards.getDashboard(dashboard).linkedPortfolios()).isEmpty();
        assertThat(dashboards.getDashboard(dashboard).valuation().pricedMarketValue()).isEqualByComparingTo("0");
        assertThat(tradeViews.listActiveTrades(otherOwner, holding)).isEmpty();
        assertThatThrownBy(() -> trade(BUY, "1", "100", JAN_10)).isInstanceOf(NotFoundException.class);
        assertThatThrownBy(() -> trades.undoLatestTrade(portfolioId, Long.parseLong(id))).isInstanceOf(NotFoundException.class);

        authenticate(owner);
        portfolios.archivePortfolio(portfolioId);
        assertThatThrownBy(() -> trade(BUY, "1", "100", JAN_10)).isInstanceOf(NotFoundException.class);
        assertThatThrownBy(() -> trade(SELL, "1", "100", JAN_10)).isInstanceOf(NotFoundException.class);
        assertThatThrownBy(() -> trades.undoLatestTrade(portfolioId, Long.parseLong(id))).isInstanceOf(NotFoundException.class);
        assertBalance("1", "100");
    }

    private List<Boolean> race(Trade.Type type, String quantity, Instant at) throws Exception {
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
            insert into investment.portfolios (name, user_id, archived, created_at, updated_at)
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

    private void trade(Trade.Type type, String quantity, String price, Instant at) {
        trades.recordTrade(portfolioId, request(type, quantity, price, at, "TRY", BigDecimal.ZERO));
    }

    private CreateTradeRequest request(Trade.Type type, String quantity, String price, Instant at, String currency, BigDecimal commission) {
        return new CreateTradeRequest(type, Long.toString(assetId), currency, quantity, price, commission, at, "Test note",
            List.of("test-tag"));
    }

    private long positionId() {
        return jdbc.queryForObject("select id from investment.positions where portfolio_id = ?", Long.class, portfolioId);
    }

    private void assertBalance(String quantity, String basis) {
        jdbc.queryForObject("select quantity, cost_basis from investment.positions where portfolio_id = ?", (rs, index) -> {
            assertThat(rs.getBigDecimal("quantity")).isEqualByComparingTo(quantity);
            assertThat(rs.getBigDecimal("cost_basis")).isEqualByComparingTo(basis);
            return true;
        }, portfolioId);
    }

    private BigDecimal profitAt(Instant date) {
        return jdbc.queryForObject("""
            select t.realized_profit from investment.trades t
            where t.position_id = ? and t.executed_at = ? and t.realized_profit is not null
            """, BigDecimal.class, positionId(), java.sql.Timestamp.from(date));
    }
}
