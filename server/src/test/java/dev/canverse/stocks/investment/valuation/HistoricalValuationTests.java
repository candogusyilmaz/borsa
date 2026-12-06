package dev.canverse.stocks.investment.valuation;

import static dev.canverse.stocks.investment.trade.Trade.Type.BUY;
import static dev.canverse.stocks.investment.trade.Trade.Type.SELL;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.Mockito.doAnswer;

import dev.canverse.stocks.account.user.User;
import dev.canverse.stocks.common.BadRequestException;
import dev.canverse.stocks.common.NotFoundException;
import dev.canverse.stocks.investment.action.AssetAction;
import dev.canverse.stocks.investment.action.CorporateActionService;
import dev.canverse.stocks.investment.dashboard.CreateDashboardRequest;
import dev.canverse.stocks.investment.dashboard.DashboardController;
import dev.canverse.stocks.investment.dashboard.DashboardService;
import dev.canverse.stocks.investment.portfolio.PortfolioController;
import dev.canverse.stocks.investment.portfolio.PortfolioService;
import dev.canverse.stocks.investment.trade.CreateTradeRequest;
import dev.canverse.stocks.investment.trade.Trade;
import dev.canverse.stocks.investment.trade.TradeResponse;
import dev.canverse.stocks.investment.trade.TradeService;
import dev.canverse.stocks.investment.trade.TradeViewRepository;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

@SpringBootTest
class HistoricalValuationTests {
    @Autowired
    private JdbcTemplate jdbc;
    @Autowired
    private TransactionTemplate transaction;
    @Autowired
    private TradeService trades;
    @Autowired
    private TradeViewRepository tradeViews;
    @Autowired
    private PortfolioService portfolios;
    @Autowired
    private PortfolioController portfolioController;
    @Autowired
    private DashboardService dashboards;
    @Autowired
    private DashboardController dashboardController;
    @Autowired
    private CorporateActionService actions;
    @MockitoSpyBean
    private HistoricalValuationRepository valuationRepository;

    private final List<Long> userIds = new ArrayList<>();
    private final List<Long> portfolioIds = new ArrayList<>();
    private final List<Long> dashboardIds = new ArrayList<>();
    private final List<Long> assetIds = new ArrayList<>();
    private final List<Long> marketIds = new ArrayList<>();
    private final List<Long> batchIds = new ArrayList<>();
    private final List<LocalDate> fxDates = new ArrayList<>();

    private long owner;
    private long portfolioId;
    private long marketId;
    private String marketCode;

    @BeforeEach
    void setUp() {
        owner = createUser();
        portfolioId = createPortfolio(owner);
        marketCode = "HV-" + UUID.randomUUID().toString().substring(0, 6).toUpperCase();
        marketId = createMarket(marketCode, "Europe/Istanbul");
        authenticate(owner);
    }

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
        transaction.executeWithoutResult(status -> {
            for (var dId : dashboardIds) {
                jdbc.update("delete from investment.dashboard_portfolios where dashboard_id = ?", dId);
                jdbc.update("delete from investment.dashboards where id = ?", dId);
            }
            for (var pId : portfolioIds) {
                jdbc.update("""
                    delete from investment.position_split_adjustments s using investment.positions p
                    where s.position_id = p.id and p.portfolio_id = ?
                    """, pId);
                jdbc.update(
                    "delete from investment.trades t using investment.positions p where t.position_id = p.id and p.portfolio_id = ?", pId);
                jdbc.update("delete from investment.positions where portfolio_id = ?", pId);
                jdbc.update("delete from investment.dashboard_portfolios where portfolio_id = ?", pId);
                jdbc.update("delete from investment.portfolios where id = ?", pId);
            }
            for (var fxDate : fxDates) {
                jdbc.update("delete from public.fx_daily_rates where fixing_date = ?", fxDate);
                jdbc.update("delete from public.fx_daily_fixings where fixing_date = ?", fxDate);
            }
            for (var aId : assetIds) {
                jdbc.update("delete from market.asset_daily_prices where asset_id = ?", aId);
                jdbc.update("delete from market.asset_action_coverage where asset_id = ?", aId);
                jdbc.update("delete from market.asset_actions where asset_id = ?", aId);
                jdbc.update("delete from market.assets where id = ?", aId);
            }
            for (var mId : marketIds) {
                jdbc.update("delete from market.market_sessions where market_id = ?", mId);
                jdbc.update("delete from market.markets where id = ?", mId);
            }
            for (var bId : batchIds) {
                jdbc.update("delete from market.data_import_batches where id = ?", bId);
            }
            for (var uId : userIds) {
                jdbc.update("delete from account.users where id = ?", uId);
            }
        });
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void selectsLatestSessionOnceWhenDelayedClosesActivateOnTheSameUtcDay(boolean partial) {
        var jan3 = LocalDate.parse("2024-01-03");
        var jan5 = LocalDate.parse("2024-01-05");
        long sessions = createBatch("MARKET_SESSIONS", jan3, jan5);
        seedSession(marketId, "2024-01-03", true, Instant.parse("2024-01-05T01:00:00Z"), sessions);
        seedSession(marketId, "2024-01-04", true, Instant.parse("2024-01-05T02:00:00Z"), sessions);
        seedSession(marketId, "2024-01-05", false, null, sessions);

        long asset = createAsset(marketId, "DELAYED", "USD", jan3, null);
        actions.recordCoverage(marketCode, "DELAYED", jan3, jan5.plusDays(2), "ref:delayed");
        long prices = createBatch("DAILY_CLOSE", jan3, jan5);
        seedClose(asset, "2024-01-03", "USD", "13", prices);
        seedClose(asset, "2024-01-04", "USD", "14", prices);
        trades.recordTrade(portfolioId, new CreateTradeRequest(BUY, Long.toString(asset), "USD", "2", "10", BigDecimal.ZERO,
            Instant.parse("2024-01-03T10:00:00Z"), null, List.of()));
        if (partial) {
            long unpriced = createAsset(marketId, "UNPRICED", "USD", jan3, null);
            actions.recordCoverage(marketCode, "UNPRICED", jan3, jan5.plusDays(2), "ref:unpriced");
            trades.recordTrade(portfolioId, new CreateTradeRequest(BUY, Long.toString(unpriced), "USD", "1", "10", BigDecimal.ZERO,
                Instant.parse("2024-01-03T10:00:00Z"), null, List.of()));
        }

        var series = portfolioController.historicalPortfolioValuation(Long.toString(portfolioId), jan3, jan5, "USD");
        assertThat(series.points()).extracting(HistoricalValuationSeries.ValuationPoint::date)
            .containsExactly(jan3, jan3.plusDays(1), jan5);
        assertThat(series.points().subList(0, 2)).allSatisfy(day -> assertThat(day.missingReasons()).containsExactly("MISSING_CALENDAR"));
        var point = series.points().getLast();
        if (partial) {
            assertThat(point.marketValue()).isNull();
            assertThat(point.missingReasons()).containsExactly("MISSING_CLOSE");
        } else {
            assertValued(point, "28", "2024-01-04", null);
        }
        assertThat(point.pricedMarketValue()).isEqualByComparingTo("28");
        assertThat(point.positionsInScope()).isEqualTo(partial ? 2 : 1);
        assertThat(point.positionsValued()).isEqualTo(1);
        assertThat(point.oldestPriceDate()).isEqualTo(jan5.minusDays(1));
    }

    @Test
    void overlappingRangesAgreeWhenTheFirstCloseBecomesEligibleAfterTheReportStarts() {
        var first = LocalDate.parse("2024-01-03");
        var next = first.plusDays(1);
        var eligible = first.plusDays(2);
        long asset = createAsset(marketId, "DELAY", "TRY", first, null);
        actions.recordCoverage(marketCode, "DELAY", first, eligible.plusDays(2), "synthetic:coverage");
        var sessions = createBatch("MARKET_SESSIONS", first, eligible);
        seedSession(marketId, first.toString(), true, Instant.parse("2024-01-05T02:00:00Z"), sessions);
        seedSession(marketId, next.toString(), false, null, sessions);
        seedSession(marketId, eligible.toString(), false, null, sessions);
        seedClose(asset, first.toString(), "TRY", "14", createBatch("DAILY_CLOSE", first, first));
        recordTrade(asset, BUY, "2", "10", "2024-01-03T10:00:00Z");
        var broad = portfolioController.historicalPortfolioValuation(Long.toString(portfolioId), first, eligible, "TRY").points();
        var narrow = portfolioController.historicalPortfolioValuation(Long.toString(portfolioId), next, eligible, "TRY").points();
        assertThat(narrow).isEqualTo(broad.subList(1, broad.size()));
        assertMissing(narrow.getFirst(), "MISSING_CALENDAR");
        assertValued(narrow.getLast(), "28", first.toString(), null);
    }

    @Test
    void carriesAnExactMidnightCloseOnlyFromTheNextUtcDayAndStopsAtACalendarGap() {
        var first = LocalDate.parse("2024-01-04");
        var last = first.plusDays(5);
        long asset = createAsset(marketId, "MIDNIGHT", "TRY", first, null);
        actions.recordCoverage(marketCode, "MIDNIGHT", first, last.plusDays(2), "ref:midnight");
        long sessions = createBatch("MARKET_SESSIONS", first, last);
        seedSession(marketId, "2024-01-04", true, Instant.parse("2024-01-04T17:00:00Z"), sessions);
        seedSession(marketId, "2024-01-05", true, Instant.parse("2024-01-06T00:00:00Z"), sessions);
        seedSession(marketId, "2024-01-06", false, null, sessions);
        seedSession(marketId, "2024-01-08", false, null, sessions);
        seedSession(marketId, "2024-01-09", true, Instant.parse("2024-01-09T17:00:00Z"), sessions);
        long prices = createBatch("DAILY_CLOSE", first, last);
        seedClose(asset, "2024-01-04", "TRY", "13", prices);
        seedClose(asset, "2024-01-05", "TRY", "14", prices);
        recordTrade(asset, BUY, "2", "10", "2024-01-04T10:00:00Z");

        var points = portfolioController.historicalPortfolioValuation(Long.toString(portfolioId), first, last, "TRY").points();
        assertValued(points.get(0), "26", "2024-01-04", null);
        assertMissing(points.get(1), "MISSING_CALENDAR");
        assertValued(points.get(2), "28", "2024-01-05", null);
        assertMissing(points.get(3), "MISSING_CALENDAR");
        assertMissing(points.get(4), "MISSING_CALENDAR");
        assertMissing(points.get(5), "MISSING_CLOSE");
    }

    @ParameterizedTest
    @CsvSource({"Europe/Istanbul,2024-03-08,2024-03-08T21:00:00Z,56", "America/New_York,2024-03-08,2024-03-09T05:00:00Z,ambiguous",
        "America/Havana,2024-03-09,2024-03-10T05:00:00Z,ambiguous", "UTC,2024-03-08,2024-03-09T00:00:00Z,56"})
    void keepsDateOnlySplitReportingEligibilityAcrossTimezonesAndMidnightTransitions(String timezone, LocalDate actionDay,
        Instant sqlLocalDayEnd, String actionDayValue) {
        var zone = ZoneId.of(timezone);
        var after = actionDay.plusDays(1);
        var sqlMidnight = jdbc.queryForObject("select cast(? as date)::timestamp at time zone ?",
            (rs, index) -> rs.getObject(1, OffsetDateTime.class).toInstant(), after, timezone);
        assertThat(sqlMidnight).isEqualTo(sqlLocalDayEnd);
        var expectedReportingDay = sqlLocalDayEnd.isAfter(after.atStartOfDay(ZoneId.of("UTC")).toInstant()) ? after : actionDay;
        assertThat(HistoricalValuationService.dateOnlyReportingDay(actionDay, zone)).isEqualTo(expectedReportingDay);

        var code = marketCode + "-D";
        long market = createMarket(code, timezone);
        var first = actionDay.minusDays(1);
        long asset = createAsset(market, "DATEONLY", "TRY", first.minusDays(1), null);
        actions.recordCoverage(code, "DATEONLY", first.minusDays(1), after.plusDays(2), "ref:date-only");
        long sessions = createBatch("MARKET_SESSIONS", first, after);
        long prices = createBatch("DAILY_CLOSE", first, after);
        for (int i = 0; i < 3; i++) {
            var day = first.plusDays(i);
            seedSession(market, day.toString(), true, Instant.parse(day + "T20:00:00Z"), sessions);
            seedClose(asset, day.toString(), "TRY", Integer.toString(13 + i), prices);
        }
        recordTrade(asset, BUY, "2", "10", first + "T10:00:00Z");
        var split = actions.recordAction(code, "DATEONLY", actionDay, null, AssetAction.Kind.SPLIT, 1L, 2L, "ref:date-only");
        actions.applyAdjustment(owner, findPosition(portfolioId, asset), split.id(), "ref:confirmed");

        var points = portfolioController.historicalPortfolioValuation(Long.toString(portfolioId), first, after, "TRY").points();
        if (actionDay.atStartOfDay(zone).toInstant().isBefore(actionDay.atStartOfDay(ZoneId.of("UTC")).toInstant())) {
            assertMissing(points.get(0), "UNRECONCILED_QUANTITY");
        } else {
            assertValued(points.get(0), "26", first.toString(), null);
        }
        if ("ambiguous".equals(actionDayValue)) {
            assertMissing(points.get(1), "UNRECONCILED_QUANTITY");
        } else {
            assertValued(points.get(1), actionDayValue, actionDay.toString(), null);
        }
        assertValued(points.get(2), "60", after.toString(), null);
        assertThat(portfolioController.historicalPortfolioValuation(Long.toString(portfolioId), actionDay, after, "TRY").points())
            .isEqualTo(points.subList(1, 3));
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void requiresMatchingShareUnitsWhenTheNextLocalMidnightOccursTwice(boolean timestamped) {
        var before = LocalDate.parse("2024-10-25");
        var actionDay = before.plusDays(1);
        var after = actionDay.plusDays(1);
        var timezone = "Atlantic/Azores";
        var cutoff = Instant.parse("2024-10-27T00:00:00Z");
        assertThat(after.atStartOfDay(ZoneId.of(timezone)).toInstant()).isEqualTo(cutoff);
        var sqlMidnight = jdbc.queryForObject("select cast(? as date)::timestamp at time zone ?",
            (rs, index) -> rs.getObject(1, OffsetDateTime.class).toInstant(), after, timezone);
        assertThat(sqlMidnight).isEqualTo(Instant.parse("2024-10-27T01:00:00Z"));

        var code = marketCode + "-A";
        long market = createMarket(code, timezone);
        long asset = createAsset(market, "AZORES", "USD", before, null);
        actions.recordCoverage(code, "AZORES", before, after.plusDays(1), "ref:azores");
        long sessions = createBatch("MARKET_SESSIONS", before, after);
        long prices = createBatch("DAILY_CLOSE", before, after);
        for (var day : before.datesUntil(after.plusDays(1)).toList()) {
            seedSession(market, day.toString(), true, Instant.parse(day + "T20:00:00Z"), sessions);
            seedClose(asset, day.toString(), "USD", day.equals(before) ? "28" : "14", prices);
        }
        trades.recordTrade(portfolioId, new CreateTradeRequest(BUY, Long.toString(asset), "USD", "2", "28", BigDecimal.ZERO,
            Instant.parse("2024-10-25T12:00:00Z"), null, List.of()));
        var split = actions.recordAction(code, "AZORES", actionDay, timestamped ? Instant.parse("2024-10-26T12:00:00Z") : null,
            AssetAction.Kind.SPLIT, 1L, 2L, "ref:azores");
        actions.applyAdjustment(owner, findPosition(portfolioId, asset), split.id(), "ref:confirmed");

        var points = portfolioController.historicalPortfolioValuation(Long.toString(portfolioId), before, after, "USD").points();
        assertThat(points).extracting(HistoricalValuationSeries.ValuationPoint::date).containsExactly(before, actionDay, after);
        assertValued(points.getFirst(), "56", before.toString(), null);
        if (timestamped) {
            assertValued(points.get(1), "56", actionDay.toString(), null);
        } else {
            assertMissing(points.get(1), "UNRECONCILED_QUANTITY");
        }
        assertValued(points.getLast(), "56", after.toString(), null);

        if (!timestamped) {
            trades.recordTrade(portfolioId, new CreateTradeRequest(BUY, Long.toString(asset), "USD", "1", "14", BigDecimal.ZERO,
                Instant.parse("2024-10-27T01:30:00Z"), null, List.of()));
            var afterRepeatedMidnight = portfolioController.historicalPortfolioValuation(Long.toString(portfolioId), after, after, "USD")
                .points()
                .getFirst();
            assertValued(afterRepeatedMidnight, "70", after.toString(), null);
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"UNRESOLVED_ACTION", "UNKNOWN_ACTION_COVERAGE", "UNRECONCILED_QUANTITY"})
    void unresolvedLocalActionAndCoverageExpiryAffectTheUtcDayThatIncludesThem(String reason) {
        var before = LocalDate.parse("2024-01-04");
        var affected = before.plusDays(1);
        var localBoundary = affected.plusDays(1);
        long sessions = createBatch("MARKET_SESSIONS", before, localBoundary);
        long prices = createBatch("DAILY_CLOSE", before, localBoundary);
        long asset = createAsset(marketId, "BOUNDARY", "TRY", before, null);
        for (var day : before.datesUntil(localBoundary.plusDays(1)).toList()) {
            seedSession(marketId, day.toString(), true, Instant.parse(day + "T15:00:00Z"), sessions);
            seedClose(asset, day.toString(), "TRY", day.equals(localBoundary) ? "14" : "28", prices);
        }
        recordTrade(asset, BUY, "2", "28", "2024-01-04T10:00:00Z");
        var coverageEnds = reason.equals("UNKNOWN_ACTION_COVERAGE");
        actions.recordCoverage(marketCode, "BOUNDARY", before, coverageEnds ? localBoundary : localBoundary.plusDays(2),
            "ref:boundary-coverage");
        if (!coverageEnds) {
            var action = actions.recordAction(marketCode, "BOUNDARY", localBoundary, null, AssetAction.Kind.SPLIT, 1L, 2L,
                "ref:boundary-action");
            if (reason.equals("UNRECONCILED_QUANTITY")) {
                actions.applyAdjustment(owner, findPosition(portfolioId, asset), action.id(), "ref:confirmed-boundary");
            }
        }

        var id = Long.toString(portfolioId);
        var points = portfolioController.historicalPortfolioValuation(id, before, localBoundary, "TRY").points();
        assertValued(points.getFirst(), "56", before.toString(), null);
        // January 6 starts at 21:00 UTC on January 5 in this market.
        assertMissing(points.get(1), reason);
        assertThat(portfolioController.historicalPortfolioValuation(id, affected, affected, "TRY").points()).containsExactly(points.get(1));
        assertThat(portfolioController.historicalPortfolioValuation(id, affected, localBoundary, "TRY").points())
            .isEqualTo(points.subList(1, 3));
    }

    @Test
    void appliesAnActionAtExclusiveUtcMidnightOnlyToTheNextReportingDay() {
        var before = LocalDate.parse("2024-01-05");
        var actionDay = before.plusDays(1);
        var after = actionDay.plusDays(1);
        long asset = createAsset(marketId, "CUTOFFSPLIT", "TRY", before, null);
        actions.recordCoverage(marketCode, "CUTOFFSPLIT", before, after.plusDays(2), "ref:cutoff");
        long sessions = createBatch("MARKET_SESSIONS", before, after);
        seedSession(marketId, before.toString(), true, Instant.parse("2024-01-05T15:00:00Z"), sessions);
        seedSession(marketId, actionDay.toString(), false, null, sessions);
        seedSession(marketId, after.toString(), true, Instant.parse("2024-01-07T15:00:00Z"), sessions);
        long prices = createBatch("DAILY_CLOSE", before, after);
        seedClose(asset, before.toString(), "TRY", "28", prices);
        seedClose(asset, after.toString(), "TRY", "14", prices);
        recordTrade(asset, BUY, "2", "28", "2024-01-05T10:00:00Z");
        var split = actions.recordAction(marketCode, "CUTOFFSPLIT", actionDay, Instant.parse("2024-01-06T00:00:00Z"),
            AssetAction.Kind.SPLIT, 1L, 2L, "ref:cutoff");
        actions.applyAdjustment(owner, findPosition(portfolioId, asset), split.id(), "ref:confirmed");

        var points = portfolioController.historicalPortfolioValuation(Long.toString(portfolioId), before, after, "TRY").points();
        assertValued(points.getFirst(), "56", before.toString(), null);
        assertMissing(points.get(1), "INCOMPATIBLE_SHARE_UNITS");
        assertValued(points.getLast(), "56", after.toString(), null);
    }

    @Test
    void withholdsAllValuesForAnEmptyLedgerWithAConfirmedSplitAndKeepsValidMarksInTheSubtotal() {
        var before = LocalDate.parse("2024-11-04");
        var actionDay = before.plusDays(1);
        var after = actionDay.plusDays(1);
        long asset = createAsset(marketId, "ORPHAN", "USD", before, null);
        actions.recordCoverage(marketCode, "ORPHAN", before, after.plusDays(1), "ref:orphan");
        var split = actions.recordAction(marketCode, "ORPHAN", actionDay, Instant.parse("2024-11-05T10:00:00Z"), AssetAction.Kind.SPLIT, 1L,
            2L, "ref:orphan");
        long emptyPortfolio = createPortfolio(owner);
        transaction.executeWithoutResult(status -> {
            for (long portfolio : List.of(portfolioId, emptyPortfolio)) {
                long position = jdbc.queryForObject("""
                    insert into investment.positions (portfolio_id, asset_id, currency_code, quantity, cost_basis, created_at, updated_at)
                    values (?, ?, 'USD', 0, 0, now(), now()) returning id
                    """, Long.class, portfolio, asset);
                if (portfolio == portfolioId) {
                    jdbc.update("""
                        insert into investment.position_split_adjustments
                            (position_id, action_id, asset_id, quantity_before, quantity_after, confirmation_ref)
                        values (?, ?, ?, 2, 4, 'ref:orphan')
                        """, position, split.id(), asset);
                }
            }
        });

        long sessions = createBatch("MARKET_SESSIONS", before, after);
        long prices = createBatch("DAILY_CLOSE", before, after);
        long validAsset = createAsset(marketId, "VALID", "USD", before, null);
        actions.recordCoverage(marketCode, "VALID", before, after.plusDays(2), "ref:valid");
        for (var day : before.datesUntil(after.plusDays(1)).toList()) {
            seedSession(marketId, day.toString(), true, Instant.parse(day + "T20:00:00Z"), sessions);
            seedClose(asset, day.toString(), "USD", "15", prices);
            seedClose(validAsset, day.toString(), "USD", "7", prices);
        }

        var orphan = portfolioController.historicalPortfolioValuation(Long.toString(portfolioId), before, after, "USD").points();
        assertThat(orphan).extracting(HistoricalValuationSeries.ValuationPoint::date).containsExactly(before, actionDay, after);
        assertThat(orphan).allSatisfy(point -> assertMissing(point, "UNRECONCILED_QUANTITY"));

        var clean = portfolioController.historicalPortfolioValuation(Long.toString(emptyPortfolio), before, after, "USD").points();
        assertThat(clean).extracting(HistoricalValuationSeries.ValuationPoint::date).containsExactly(before, actionDay, after);
        assertThat(clean).allSatisfy(point -> {
            assertThat(point.marketValue()).isEqualTo(BigDecimal.ZERO);
            assertThat(point.pricedMarketValue()).isEqualTo(BigDecimal.ZERO);
            assertThat(point.positionsInScope()).isZero();
            assertThat(point.positionsValued()).isZero();
            assertThat(point.oldestPriceDate()).isNull();
            assertThat(point.fxRateDate()).isNull();
            assertThat(point.missingReasons()).isEmpty();
        });

        trades.recordTrade(portfolioId, new CreateTradeRequest(BUY, Long.toString(validAsset), "USD", "2", "7", BigDecimal.ZERO,
            Instant.parse("2024-11-04T10:00:00Z"), null, List.of()));
        var mixed = portfolioController.historicalPortfolioValuation(Long.toString(portfolioId), before, after, "USD").points();
        assertThat(mixed).extracting(HistoricalValuationSeries.ValuationPoint::date).containsExactly(before, actionDay, after);
        assertThat(mixed).allSatisfy(point -> {
            assertThat(point.marketValue()).isNull();
            assertThat(point.pricedMarketValue()).isEqualByComparingTo("14");
            assertThat(point.positionsInScope()).isEqualTo(2);
            assertThat(point.positionsValued()).isEqualTo(1);
            assertThat(point.oldestPriceDate()).isEqualTo(point.date());
            assertThat(point.fxRateDate()).isNull();
            assertThat(point.missingReasons()).containsExactly("UNRECONCILED_QUANTITY");
        });
    }

    @Test
    void appliesAConfirmedAfterCloseSplitBeforeASaleAtTheSameInstant() {
        var day = LocalDate.parse("2024-01-05");
        var next = day.plusDays(1);
        long asset = createAsset(marketId, "AFTERCLOSE", "TRY", day.minusDays(1), null);
        actions.recordCoverage(marketCode, "AFTERCLOSE", day.minusDays(1), next.plusDays(2), "ref:split");
        long sessions = createBatch("MARKET_SESSIONS", day, next);
        seedSession(marketId, day.toString(), true, Instant.parse("2024-01-05T15:00:00Z"), sessions);
        seedSession(marketId, next.toString(), true, Instant.parse("2024-01-06T15:00:00Z"), sessions);
        long prices = createBatch("DAILY_CLOSE", day, next);
        seedClose(asset, day.toString(), "TRY", "26", prices);
        seedClose(asset, next.toString(), "TRY", "14", prices);
        recordTrade(asset, BUY, "2", "10", "2024-01-05T10:00:00Z");
        var splitAt = "2024-01-05T18:00:00Z";
        var split = actions.recordAction(marketCode, "AFTERCLOSE", day, Instant.parse(splitAt), AssetAction.Kind.SPLIT, 1L, 2L,
            "ref:after-close");
        actions.applyAdjustment(owner, findPosition(portfolioId, asset), split.id(), "ref:confirmed");
        recordTrade(asset, SELL, "3", "14", splitAt);

        var points = portfolioController.historicalPortfolioValuation(Long.toString(portfolioId), day, next, "TRY").points();
        assertMissing(points.getFirst(), "INCOMPATIBLE_SHARE_UNITS");
        assertValued(points.getLast(), "14", next.toString(), null);
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void reportsUnreconciledHoldingsBeforeCalendarOrCoverageFailures(boolean negativeTrade) {
        var day = LocalDate.parse("2024-01-05");
        long asset = createAsset(marketId, "INCONSISTENT", "TRY", day.minusDays(1), null);
        transaction.executeWithoutResult(status -> {
            long position = jdbc.queryForObject("""
                insert into investment.positions (portfolio_id, asset_id, currency_code, quantity, cost_basis, created_at, updated_at)
                values (?, ?, 'TRY', ?, ?, now(), now()) returning id
                """, Long.class, portfolioId, asset, negativeTrade ? 0 : 1, negativeTrade ? 0 : 10);
            if (negativeTrade) {
                jdbc.update("""
                    insert into investment.trades (position_id, type, quantity, price, commission, executed_at, updated_at,
                                                  post_trade_quantity, post_trade_cost_basis)
                    values (?, 'SELL', 1, 10, 0, '2024-01-05T10:00:00Z', now(), 0, 0)
                    """, position);
            }
        });
        var points = portfolioController.historicalPortfolioValuation(Long.toString(portfolioId), day.minusDays(1), day, "TRY").points();
        if (negativeTrade) {
            assertThat(points.getFirst().positionsInScope()).isZero();
        } else {
            assertMissing(points.getFirst(), "UNRECONCILED_QUANTITY");
        }
        assertMissing(points.getLast(), "UNRECONCILED_QUANTITY");
    }

    @ParameterizedTest
    @CsvSource({"2024-01-06T14:00:00Z,,28,INCOMPATIBLE_SHARE_UNITS", "2024-01-06T20:00:00Z,,14,56", "2024-01-06T18:00:00Z,,14,56",
        ",,28,INCOMPATIBLE_SHARE_UNITS", ",,14,INCOMPATIBLE_SHARE_UNITS", ",2024-01-06T19:00:00Z,14,56",
        "2024-01-06T20:00:00Z,,,MISSING_CLOSE", ",,,MISSING_CALENDAR"})
    void needsSessionEvidenceForTheShareUnitsOfATimestampedSplit(Instant closesAt, Instant opensAt, String close, String expected) {
        var day = LocalDate.parse("2024-01-06");
        long asset = createAsset(marketId, "SHAREUNITS", "TRY", day.minusDays(1), null);
        actions.recordCoverage(marketCode, "SHAREUNITS", day.minusDays(1), day.plusDays(2), "ref:share-units");
        if (!expected.equals("MISSING_CALENDAR")) {
            seedSession(marketId, day.toString(), true, closesAt, createBatch("MARKET_SESSIONS", day, day));
            if (opensAt != null) {
                transaction.executeWithoutResult(status -> jdbc.update("""
                    update market.market_sessions set opens_at = ? where market_id = ? and trading_date = ?
                    """, java.sql.Timestamp.from(opensAt), marketId, day));
            }
        }
        if (close != null) {
            seedClose(asset, day.toString(), "TRY", close, createBatch("DAILY_CLOSE", day, day));
        }
        recordTrade(asset, BUY, "2", "28", "2024-01-05T10:00:00Z");
        var split = actions.recordAction(marketCode, "SHAREUNITS", day, Instant.parse("2024-01-06T18:00:00Z"), AssetAction.Kind.SPLIT, 1L,
            2L, "ref:share-units");
        actions.applyAdjustment(owner, findPosition(portfolioId, asset), split.id(), "ref:confirmed");

        var point = portfolioController.historicalPortfolioValuation(Long.toString(portfolioId), day, day, "TRY").points().getFirst();
        if (expected.equals("56")) {
            assertValued(point, expected, day.toString(), null);
            assertThat(point.positionsValued()).isEqualTo(1);
        } else {
            assertMissing(point, expected);
        }
    }

    @ParameterizedTest
    @CsvSource({"2024-01-06T11:59:59.999999Z,2024-01-06T12:00:00Z,2,false,missing,missing",
        "2024-01-06T12:00:00Z,2024-01-06T12:00:00Z,2,false,missing,missing",
        "2024-01-06T12:00:00.000001Z,2024-01-06T12:00:00Z,2,false,zero,zero", "2024-01-05T10:00:00Z,2024-01-06T12:00:00Z,2,false,zero,zero",
        "2024-01-07T00:00:00Z,2024-01-07T00:00:00Z,2,false,20,missing", "2024-01-06T12:00:00Z,2024-01-06T12:00:00Z,1,false,missing,missing",
        "2024-01-06T13:00:00Z,2024-01-06T12:00:00Z,2,true,zero,20"})
    void checksPreTradeExposureToUnresolvedActions(Instant effectiveAt, String saleAt, String saleQuantity, boolean reopen,
        String middleValue, String lastValue) {
        var first = LocalDate.parse("2024-01-05");
        var middle = first.plusDays(1);
        var last = middle.plusDays(1);
        long asset = createAsset(marketId, "EXPOSURE", "TRY", first, null);
        actions.recordCoverage(marketCode, "EXPOSURE", first, last.plusDays(2), "ref:exposure");
        long sessions = createBatch("MARKET_SESSIONS", first, last);
        long prices = createBatch("DAILY_CLOSE", first, last);
        for (var day = first; !day.isAfter(last); day = day.plusDays(1)) {
            seedSession(marketId, day.toString(), true, Instant.parse(day + "T21:00:00Z"), sessions);
            seedClose(asset, day.toString(), "TRY", "10", prices);
        }
        recordTrade(asset, BUY, "2", "10", "2024-01-05T10:00:00Z");
        recordTrade(asset, SELL, saleQuantity, "10", saleAt);
        if (reopen) {
            recordTrade(asset, BUY, "2", "10", "2024-01-07T10:00:00Z");
        }
        actions.recordAction(marketCode, "EXPOSURE", LocalDate.ofInstant(effectiveAt, ZoneId.of("Europe/Istanbul")), effectiveAt,
            AssetAction.Kind.UNSUPPORTED, null, null, "ref:unsupported");

        var id = Long.toString(portfolioId);
        var points = portfolioController.historicalPortfolioValuation(id, first, last, "TRY").points();
        assertValued(points.getFirst(), "20", first.toString(), null);
        assertExposurePoint(points.get(1), middleValue);
        assertExposurePoint(points.getLast(), lastValue);

        if (effectiveAt.equals(Instant.parse("2024-01-07T00:00:00Z"))) {
            assertValued(portfolioController.historicalPortfolioValuation(id, first, middle, "TRY").points().getLast(), "20",
                middle.toString(), null);
        }
        if (effectiveAt.equals(Instant.parse(saleAt)) && saleQuantity.equals("2") && middleValue.equals("missing")) {
            long unaffected = createAsset(marketId, "UNAFFECTED", "TRY", middle, null);
            actions.recordCoverage(marketCode, "UNAFFECTED", middle, last.plusDays(1), "ref:unaffected");
            seedClose(unaffected, middle.toString(), "TRY", "7", prices);
            recordTrade(unaffected, BUY, "1", "7", "2024-01-06T10:00:00Z");
            var partial = portfolioController.historicalPortfolioValuation(id, middle, middle, "TRY").points().getFirst();
            assertThat(partial.marketValue()).isNull();
            assertThat(partial.pricedMarketValue()).isEqualByComparingTo("7");
            assertThat(partial.positionsInScope()).isEqualTo(2);
            assertThat(partial.positionsValued()).isEqualTo(1);
            assertThat(partial.missingReasons()).containsExactly("UNRESOLVED_ACTION");
        }
    }

    private static void assertExposurePoint(HistoricalValuationSeries.ValuationPoint point, String expected) {
        switch (expected) {
            case "missing" -> assertMissing(point, "UNRESOLVED_ACTION");
            case "zero" -> {
                assertThat(point.marketValue()).isEqualTo(BigDecimal.ZERO);
                assertThat(point.pricedMarketValue()).isEqualTo(BigDecimal.ZERO);
                assertThat(point.positionsInScope()).isZero();
                assertThat(point.positionsValued()).isZero();
                assertThat(point.missingReasons()).isEmpty();
            }
            default -> assertValued(point, expected, point.date().toString(), null);
        }
    }

    @Test
    void convertsEachHoldingBeforeAddingRepeatedAssetsAndReconcilesLaterTrades() {
        var day = LocalDate.parse("2024-01-05");
        long usd = createAsset(marketId, "ROUNDUSD", "USD", day, null);
        long tryAsset = createAsset(marketId, "ROUNDTRY", "TRY", day, null);
        actions.recordCoverage(marketCode, "ROUNDUSD", day, day.plusDays(2), "ref:round");
        actions.recordCoverage(marketCode, "ROUNDTRY", day, day.plusDays(2), "ref:round");
        long sessions = createBatch("MARKET_SESSIONS", day, day);
        seedSession(marketId, day.toString(), true, null, sessions);
        long prices = createBatch("DAILY_CLOSE", day, day);
        seedClose(usd, day.toString(), "USD", "1", prices);
        seedClose(tryAsset, day.toString(), "TRY", "1", prices);
        long fx = createBatch("FX_FIXINGS", day, day);
        seedFx(day.toString(), Map.of("USD", "3", "TRY", "2"), fx);
        long other = createPortfolio(owner);
        for (long portfolio : List.of(portfolioId, other)) {
            trades.recordTrade(portfolio, new CreateTradeRequest(BUY, Long.toString(usd), "USD", "1", "1", BigDecimal.ZERO,
                Instant.parse("2024-01-05T10:00:00Z"), null, List.of()));
        }
        trades.recordTrade(other, new CreateTradeRequest(BUY, Long.toString(usd), "USD", "1", "1", BigDecimal.ZERO,
            Instant.parse("2024-01-06T10:00:00Z"), null, List.of()));
        recordTrade(tryAsset, BUY, "1", "1", "2024-01-05T10:00:00Z");
        var eur = jdbc.queryForObject("select id from public.currencies where code = 'EUR'", String.class);
        dashboards.create(new CreateDashboardRequest("Rounding", eur, List.of(Long.toString(portfolioId), Long.toString(other))));
        long dashboard = Long.parseLong(dashboards.listDashboards().getFirst().id());
        dashboardIds.add(dashboard);

        var point = dashboardController.historicalDashboardValuation(Long.toString(dashboard), day, day, "EUR").points().getFirst();
        assertValued(point, "1.166666666666666666", day.toString(), day);
        assertThat(point.marketValue().scale()).isEqualTo(18);
        assertThat(point.positionsValued()).isEqualTo(3);
    }

    @Test
    void returnsAll5500DatesForAnOwnedPositionWhoseFirstTradeIsAfterTheRange() {
        var end = LocalDate.parse("2024-01-05");
        var start = end.minusDays(5499);
        long asset = createAsset(marketId, "LATER", "TRY", end, null);
        recordTrade(asset, BUY, "2", "10", "2024-01-06T10:00:00Z");

        var points = portfolioController.historicalPortfolioValuation(Long.toString(portfolioId), start, end, "TRY").points();
        assertThat(points).hasSize(5500);
        assertThat(points.stream().map(HistoricalValuationSeries.ValuationPoint::date))
            .containsExactlyElementsOf(start.datesUntil(end.plusDays(1)).toList());
        assertThat(points).allSatisfy(point -> {
            assertThat(point.marketValue()).isEqualTo(BigDecimal.ZERO);
            assertThat(point.pricedMarketValue()).isEqualTo(BigDecimal.ZERO);
            assertThat(point.positionsInScope()).isZero();
            assertThat(point.positionsValued()).isZero();
            assertThat(point.missingReasons()).isEmpty();
        });
        assertThatThrownBy(
            () -> portfolioController.historicalPortfolioValuation(Long.toString(portfolioId), start.minusDays(1), end, "TRY"))
            .isInstanceOf(BadRequestException.class);
    }

    @Test
    void readsCalendarAndClosesFromTheSameSnapshotWhenAPriceChangesBetweenQueries() {
        var day = LocalDate.parse("2024-01-05");
        long asset = createAsset(marketId, "SNAPSHOT", "TRY", day, null);
        actions.recordCoverage(marketCode, "SNAPSHOT", day, day.plusDays(2), "ref:snapshot");
        seedSession(marketId, day.toString(), true, null, createBatch("MARKET_SESSIONS", day, day));
        seedClose(asset, day.toString(), "TRY", "10", createBatch("DAILY_CLOSE", day, day));
        recordTrade(asset, BUY, "2", "10", "2024-01-05T10:00:00Z");
        var writer = new TransactionTemplate(transaction.getTransactionManager());
        writer.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        var changed = new AtomicBoolean();
        doAnswer(invocation -> {
            if (changed.compareAndSet(false, true)) {
                writer.executeWithoutResult(status -> jdbc.update("""
                    update market.asset_daily_prices set close_price = 11 where asset_id = ? and trading_date = ?
                    """, asset, day));
            }
            return invocation.callRealMethod();
        }).when(valuationRepository).findRawCloses(anyCollection());

        var first = portfolioController.historicalPortfolioValuation(Long.toString(portfolioId), day, day, "TRY").points().getFirst();
        var second = portfolioController.historicalPortfolioValuation(Long.toString(portfolioId), day, day, "TRY").points().getFirst();
        assertValued(first, "20", day.toString(), null);
        assertValued(second, "22", day.toString(), null);
    }

    @Test
    void valuesOpeningBuyPartialSaleFullClosureReopenBackdatedUndoAndCarryForwardInSameCurrency() {
        long asset = createAsset(marketId, "ALPHA", "TRY", LocalDate.parse("2020-01-01"), null);
        actions.recordCoverage(marketCode, "ALPHA", LocalDate.parse("2023-12-01"), LocalDate.parse("2024-02-01"), "ref:cov");

        long sessionBatch = createBatch("MARKET_SESSIONS", LocalDate.parse("2024-01-04"), LocalDate.parse("2024-01-12"));
        // Thu Jan 4 (open), Fri Jan 5 (open), Sat Jan 6 (closed), Sun Jan 7 (closed), Mon Jan 8 (holiday closed),
        // Tue Jan 9 (open), Wed Jan 10 (open), Thu Jan 11 (open, missing close / no-trade), Fri Jan 12 (open).
        seedSession(marketId, "2024-01-04", true, null, sessionBatch);
        seedSession(marketId, "2024-01-05", true, null, sessionBatch);
        seedSession(marketId, "2024-01-06", false, null, sessionBatch);
        seedSession(marketId, "2024-01-07", false, null, sessionBatch);
        seedSession(marketId, "2024-01-08", false, null, sessionBatch);
        seedSession(marketId, "2024-01-09", true, null, sessionBatch);
        seedSession(marketId, "2024-01-10", true, null, sessionBatch);
        seedSession(marketId, "2024-01-11", true, null, sessionBatch);
        seedSession(marketId, "2024-01-12", true, null, sessionBatch);
        // Intentionally omit 2024-01-13 from market_sessions to test MISSING_CALENDAR!

        long priceBatch = createBatch("DAILY_CLOSE", LocalDate.parse("2024-01-04"), LocalDate.parse("2024-01-12"));
        seedClose(asset, "2024-01-04", "TRY", "100", priceBatch);
        seedClose(asset, "2024-01-05", "TRY", "110", priceBatch);
        seedClose(asset, "2024-01-09", "TRY", "120", priceBatch);
        seedClose(asset, "2024-01-10", "TRY", "130", priceBatch);
        // 2024-01-11 intentionally omitted (no-trade / missing close on expected open session).
        seedClose(asset, "2024-01-12", "TRY", "140", priceBatch);

        // Opened before requested range: 10 shares on Jan 4.
        recordTrade(asset, BUY, "10", "95", "2024-01-04T10:00:00Z");
        // Additional BUY within range on Saturday Jan 6 (+5 -> 15).
        recordTrade(asset, BUY, "5", "110", "2024-01-06T12:00:00Z");
        // Partial SELL on Jan 9 (-3 -> 12).
        recordTrade(asset, SELL, "3", "120", "2024-01-09T10:00:00Z");
        // Full liquidation on Jan 10 (-12 -> 0).
        recordTrade(asset, SELL, "12", "130", "2024-01-10T11:00:00Z");
        // Reopen on Jan 11 (+4 -> 4).
        recordTrade(asset, BUY, "4", "135", "2024-01-11T10:00:00Z");

        var byDate = pointsByDate(portfolioController.historicalPortfolioValuation(Long.toString(portfolioId),
            LocalDate.parse("2024-01-05"), LocalDate.parse("2024-01-13"), "TRY"));

        // Jan 5 (open): 10 * 110 = 1,100 (same currency TRY requires zero FX rows).
        assertValued(byDate.get(LocalDate.parse("2024-01-05")), "1100", "2024-01-05", null);
        // Jan 6 (weekend carry from Jan 5, +5 buy -> 15 * 110 = 1,650).
        assertValued(byDate.get(LocalDate.parse("2024-01-06")), "1650", "2024-01-05", null);
        // Jan 8 (holiday carry from Jan 5: 15 * 110 = 1,650).
        assertValued(byDate.get(LocalDate.parse("2024-01-08")), "1650", "2024-01-05", null);
        // Jan 9 (partial sale -> 12 * 120 = 1,440).
        assertValued(byDate.get(LocalDate.parse("2024-01-09")), "1440", "2024-01-09", null);
        // Jan 10 (closed to 0 -> genuine zero exposure).
        var closedDay = byDate.get(LocalDate.parse("2024-01-10"));
        assertThat(closedDay.positionsInScope()).isZero();
        assertThat(closedDay.marketValue()).isEqualByComparingTo("0");
        assertThat(closedDay.pricedMarketValue()).isEqualByComparingTo("0");
        // Jan 11 (reopened 4 shares, missing close on open session -> MISSING_CLOSE, null total, NOT carried from Jan 10!).
        assertMissing(byDate.get(LocalDate.parse("2024-01-11")), "MISSING_CLOSE");
        // Jan 12 (4 * 140 = 560).
        assertValued(byDate.get(LocalDate.parse("2024-01-12")), "560", "2024-01-12", null);
        // Jan 13 (no calendar row -> MISSING_CALENDAR).
        assertMissing(byDate.get(LocalDate.parse("2024-01-13")), "MISSING_CALENDAR");
        var fromHoliday = portfolioController
            .historicalPortfolioValuation(Long.toString(portfolioId), LocalDate.parse("2024-01-08"), LocalDate.parse("2024-01-12"), "TRY")
            .points();
        assertThat(fromHoliday).allSatisfy(point -> assertThat(point).isEqualTo(byDate.get(point.date())));

        // Undo the Jan 11 reopen trade -> Jan 11..13 become genuine zero exposure (0) without needing closes or calendar!
        var latest = tradeViews.listTrades(owner, portfolioId).stream().filter(TradeResponse::latestRecorded).findFirst().orElseThrow();
        trades.undoLatestTrade(portfolioId, Long.parseLong(latest.id()));
        var afterUndo = pointsByDate(portfolioController.historicalPortfolioValuation(Long.toString(portfolioId),
            LocalDate.parse("2024-01-05"), LocalDate.parse("2024-01-13"), "TRY"));
        // Prior historical exposure on Jan 5..9 is still valued even though the position is currently closed!
        assertValued(afterUndo.get(LocalDate.parse("2024-01-09")), "1440", "2024-01-09", null);
        assertThat(afterUndo.get(LocalDate.parse("2024-01-11")).marketValue()).isEqualByComparingTo("0");
        assertThat(afterUndo.get(LocalDate.parse("2024-01-13")).marketValue()).isEqualByComparingTo("0");
        var afterLiquidation = portfolioController
            .historicalPortfolioValuation(Long.toString(portfolioId), LocalDate.parse("2024-01-11"), LocalDate.parse("2024-01-13"), "TRY")
            .points();
        assertThat(afterLiquidation).allSatisfy(point -> assertThat(point).isEqualTo(afterUndo.get(point.date())));

        // Backdated BUY on Jan 5 (+2 -> 12 on Jan 5) immediately updates historical valuation.
        recordTrade(asset, BUY, "2", "105", "2024-01-05T09:00:00Z");
        var afterBackdated = pointsByDate(portfolioController.historicalPortfolioValuation(Long.toString(portfolioId),
            LocalDate.parse("2024-01-05"), LocalDate.parse("2024-01-05"), "TRY"));
        assertValued(afterBackdated.get(LocalDate.parse("2024-01-05")), "1320", "2024-01-05", null);
    }

    @Test
    void handlesSplitsBonusMultipliersUnconfirmedExDateIncompatibleUnitsCoverageGapsAndDelisting() {
        long aselsLike = createAsset(marketId, "ASELSX", "TRY", LocalDate.parse("2015-01-01"), null);
        long sasaLike = createAsset(marketId, "SASAX", "TRY", LocalDate.parse("2015-01-01"), null);
        long unreviewed = createAsset(marketId, "UNREV", "TRY", LocalDate.parse("2015-01-01"), null);
        long delisted = createAsset(marketId, "OZBALX", "TRY", LocalDate.parse("2015-01-01"), LocalDate.parse("2023-08-28"));

        actions.recordCoverage(marketCode, "ASELSX", LocalDate.parse("2023-08-01"), LocalDate.parse("2023-08-31"), "ref:asels");
        actions.recordCoverage(marketCode, "SASAX", LocalDate.parse("2023-08-01"), LocalDate.parse("2023-09-01"), "ref:sasa");
        actions.recordCoverage(marketCode, "OZBALX", LocalDate.parse("2023-08-01"), LocalDate.parse("2023-09-01"), "ref:ozbal");
        // UNREV intentionally has no coverage row!

        long sBatch = createBatch("MARKET_SESSIONS", LocalDate.parse("2023-08-24"), LocalDate.parse("2023-08-31"));
        seedSession(marketId, "2023-08-24", true, null, sBatch);
        seedSession(marketId, "2023-08-25", true, Instant.parse("2023-08-25T15:00:00Z"), sBatch);
        seedSession(marketId, "2023-08-26", false, null, sBatch);
        seedSession(marketId, "2023-08-27", false, null, sBatch);
        seedSession(marketId, "2023-08-28", true, null, sBatch);
        seedSession(marketId, "2023-08-29", false, null, sBatch); // Closed day to test INCOMPATIBLE_SHARE_UNITS if action lands here
        seedSession(marketId, "2023-08-30", true, null, sBatch);
        seedSession(marketId, "2023-08-31", true, null, sBatch);

        long pBatch = createBatch("DAILY_CLOSE", LocalDate.parse("2023-08-24"), LocalDate.parse("2023-08-31"));
        // ASELSX: 74 -> 37.78 across 2:1 bonus split on Aug 25; also test closed-day split on Aug 29!
        seedClose(aselsLike, "2023-08-24", "TRY", "74", pBatch);
        seedClose(aselsLike, "2023-08-25", "TRY", "37.78", pBatch);
        seedClose(aselsLike, "2023-08-28", "TRY", "38", pBatch);
        seedClose(aselsLike, "2023-08-30", "TRY", "19", pBatch);
        seedClose(aselsLike, "2023-08-31", "TRY", "20", pBatch);

        // SASAX: 43.92 -> 5.54 across 8:1 bonus split on Aug 25, then UNSUPPORTED action on Aug 30!
        seedClose(sasaLike, "2023-08-24", "TRY", "43.92", pBatch);
        seedClose(sasaLike, "2023-08-25", "TRY", "5.54", pBatch);
        seedClose(sasaLike, "2023-08-28", "TRY", "5.60", pBatch);
        seedClose(sasaLike, "2023-08-30", "TRY", "5.00", pBatch);
        seedClose(sasaLike, "2023-08-31", "TRY", "5.10", pBatch);

        // OZBALX: last trading close on Aug 25 before exclusive listed_until = 2023-08-28.
        seedClose(delisted, "2023-08-24", "TRY", "24", pBatch);
        seedClose(delisted, "2023-08-25", "TRY", "24.82", pBatch);

        // Separate portfolios per scenario to verify exact coverage codes cleanly, plus a combined dashboard!
        long pAsels = createPortfolio(owner);
        long pSasa = createPortfolio(owner);
        long pUnrev = createPortfolio(owner);
        long pDelisted = createPortfolio(owner);

        trades.recordTrade(pAsels, new CreateTradeRequest(BUY, Long.toString(aselsLike), "TRY", "100", "70", BigDecimal.ZERO,
            Instant.parse("2023-08-24T09:00:00Z"), "", List.of()));
        var aselsSplit = actions.recordAction(marketCode, "ASELSX", LocalDate.parse("2023-08-25"), Instant.parse("2023-08-25T06:40:00Z"),
            AssetAction.Kind.SPLIT, 1L, 2L, "ref:asels-split");

        // Before confirming the position adjustment, Aug 24 is valued (7,400) while Aug 25 is UNRESOLVED_ACTION (NOT 3,778 loss!).
        var beforeConfirm = pointsByDate(portfolioController.historicalPortfolioValuation(Long.toString(pAsels),
            LocalDate.parse("2023-08-24"), LocalDate.parse("2023-08-25"), "TRY"));
        assertValued(beforeConfirm.get(LocalDate.parse("2023-08-24")), "7400", "2023-08-24", null);
        assertMissing(beforeConfirm.get(LocalDate.parse("2023-08-25")), "UNRESOLVED_ACTION");

        // Confirm ASELSX adjustment (even if credited on Aug 29 in brokerage statement, effective instant is Aug 25 open!).
        long posAsels = findPosition(pAsels, aselsLike);
        actions.applyAdjustment(owner, posAsels, aselsSplit.id(), "mkk-credit:2023-08-29");

        // Also add a second split on closed day Aug 29 to prove INCOMPATIBLE_SHARE_UNITS against carried Aug 28 close!
        var closedDaySplit = actions.recordAction(marketCode, "ASELSX", LocalDate.parse("2023-08-29"),
            Instant.parse("2023-08-29T06:40:00Z"), AssetAction.Kind.SPLIT, 1L, 2L, "ref:closed-split");
        actions.applyAdjustment(owner, posAsels, closedDaySplit.id(), "ref:closed-confirm");

        var aselsSeries = pointsByDate(portfolioController.historicalPortfolioValuation(Long.toString(pAsels),
            LocalDate.parse("2023-08-24"), LocalDate.parse("2023-08-31"), "TRY"));
        assertValued(aselsSeries.get(LocalDate.parse("2023-08-24")), "7400", "2023-08-24", null);
        assertValued(aselsSeries.get(LocalDate.parse("2023-08-25")), "7556", "2023-08-25", null);
        assertValued(aselsSeries.get(LocalDate.parse("2023-08-28")), "7600", "2023-08-28", null);
        // Aug 29: 400 new-unit shares vs carried Aug 28 old-unit close -> INCOMPATIBLE_SHARE_UNITS!
        assertMissing(aselsSeries.get(LocalDate.parse("2023-08-29")), "INCOMPATIBLE_SHARE_UNITS");
        // August 31 in Istanbul starts before the exclusive cutoff for the August 30 UTC point.
        assertMissing(aselsSeries.get(LocalDate.parse("2023-08-30")), "UNKNOWN_ACTION_COVERAGE");

        // SASAX: 100 -> 800 on Aug 25 (4,392 -> 4,432), then UNSUPPORTED action on Aug 30 + apparent full sale on Aug 31!
        trades.recordTrade(pSasa, new CreateTradeRequest(BUY, Long.toString(sasaLike), "TRY", "100", "40", BigDecimal.ZERO,
            Instant.parse("2023-08-24T09:00:00Z"), "", List.of()));
        var sasaSplit = actions.recordAction(marketCode, "SASAX", LocalDate.parse("2023-08-25"), Instant.parse("2023-08-25T06:40:00Z"),
            AssetAction.Kind.SPLIT, 1L, 8L, "ref:sasa-8x");
        actions.applyAdjustment(owner, findPosition(pSasa, sasaLike), sasaSplit.id(), "ref:sasa-confirm");
        actions.recordAction(marketCode, "SASAX", LocalDate.parse("2023-08-30"), null, AssetAction.Kind.UNSUPPORTED, null, null,
            "ref:paid-rights");
        trades.recordTrade(pSasa, new CreateTradeRequest(SELL, Long.toString(sasaLike), "TRY", "800", "5.10", BigDecimal.ZERO,
            Instant.parse("2023-08-31T10:00:00Z"), "", List.of()));

        var sasaSeries = pointsByDate(portfolioController.historicalPortfolioValuation(Long.toString(pSasa), LocalDate.parse("2023-08-24"),
            LocalDate.parse("2023-08-31"), "TRY"));
        assertValued(sasaSeries.get(LocalDate.parse("2023-08-24")), "4392", "2023-08-24", null);
        assertValued(sasaSeries.get(LocalDate.parse("2023-08-25")), "4432", "2023-08-25", null);
        assertValued(sasaSeries.get(LocalDate.parse("2023-08-28")), "4480", "2023-08-28", null);
        assertMissing(sasaSeries.get(LocalDate.parse("2023-08-29")), "UNRESOLVED_ACTION");
        assertMissing(sasaSeries.get(LocalDate.parse("2023-08-30")), "UNRESOLVED_ACTION");
        // Aug 31: apparent zero balance after UNSUPPORTED action must NOT be treated as reliably closed!
        assertMissing(sasaSeries.get(LocalDate.parse("2023-08-31")), "UNRESOLVED_ACTION");
        var overlapping = portfolioController
            .historicalPortfolioValuation(Long.toString(pSasa), LocalDate.parse("2023-08-28"), LocalDate.parse("2023-08-31"), "TRY")
            .points();
        assertThat(overlapping).allSatisfy(point -> assertThat(point).isEqualTo(sasaSeries.get(point.date())));

        // UNREV: unknown corporate action coverage -> UNKNOWN_ACTION_COVERAGE.
        seedClose(unreviewed, "2023-08-24", "TRY", "10", pBatch);
        trades.recordTrade(pUnrev, new CreateTradeRequest(BUY, Long.toString(unreviewed), "TRY", "5", "10", BigDecimal.ZERO,
            Instant.parse("2023-08-24T09:00:00Z"), "", List.of()));
        var unrevPoint = portfolioController
            .historicalPortfolioValuation(Long.toString(pUnrev), LocalDate.parse("2023-08-24"), LocalDate.parse("2023-08-24"), "TRY")
            .points()
            .getFirst();
        assertMissing(unrevPoint, "UNKNOWN_ACTION_COVERAGE");

        // OZBALX: valued on Aug 25 (248.2) and weekend Aug 26..27, then OUTSIDE_LISTING from Aug 28 onward!
        trades.recordTrade(pDelisted, new CreateTradeRequest(BUY, Long.toString(delisted), "TRY", "10", "24", BigDecimal.ZERO,
            Instant.parse("2023-08-24T09:00:00Z"), "", List.of()));
        var delistedSeries = pointsByDate(portfolioController.historicalPortfolioValuation(Long.toString(pDelisted),
            LocalDate.parse("2023-08-25"), LocalDate.parse("2023-08-28"), "TRY"));
        assertValued(delistedSeries.get(LocalDate.parse("2023-08-25")), "248.2", "2023-08-25", null);
        assertValued(delistedSeries.get(LocalDate.parse("2023-08-27")), "248.2", "2023-08-25", null);
        assertMissing(delistedSeries.get(LocalDate.parse("2023-08-28")), "OUTSIDE_LISTING");

        // Dashboard combining pSasa (valued on Aug 28 = 4,480) + pDelisted (OUTSIDE_LISTING on Aug 28) -> partial priced subtotal!
        var tryCurrencyId = jdbc.queryForObject("select id from public.currencies where code = 'TRY'", String.class);
        dashboards.create(new CreateDashboardRequest("Partial", tryCurrencyId, List.of(Long.toString(pSasa), Long.toString(pDelisted))));
        long dashId = Long.parseLong(dashboards.listDashboards().getFirst().id());
        dashboardIds.add(dashId);
        var dashAug28 = dashboardController
            .historicalDashboardValuation(Long.toString(dashId), LocalDate.parse("2023-08-28"), LocalDate.parse("2023-08-28"), null)
            .points()
            .getFirst();
        assertThat(dashAug28.positionsInScope()).isEqualTo(2);
        assertThat(dashAug28.positionsValued()).isEqualTo(1);
        assertThat(dashAug28.marketValue()).isNull();
        assertThat(dashAug28.pricedMarketValue()).isEqualByComparingTo("4480");
        assertThat(dashAug28.missingReasons()).containsExactly("OUTSIDE_LISTING");
    }

    @Test
    void convertsHistoricalEcbRatesHandlesLegacyExecutionCurrencyMissingLegsIsolationAndBounds() {
        long bistAsset = createAsset(marketId, "LEGACY", "TRY", LocalDate.parse("2020-01-01"), null);
        actions.recordCoverage(marketCode, "LEGACY", LocalDate.parse("2022-02-01"), LocalDate.parse("2022-04-01"), "ref:legacy");

        long nyMarket = createMarket("NY-" + UUID.randomUUID().toString().substring(0, 6).toUpperCase(), "America/New_York");
        long nyCodeAsset = createAsset(nyMarket, "USX", "USD", LocalDate.parse("2020-01-01"), null);
        var nyCode = jdbc.queryForObject("select code from market.markets where id = ?", String.class, nyMarket);
        actions.recordCoverage(nyCode, "USX", LocalDate.parse("2022-02-01"), LocalDate.parse("2022-04-01"), "ref:usx");

        long sBatch = createBatch("MARKET_SESSIONS", LocalDate.parse("2022-03-01"), LocalDate.parse("2022-03-03"));
        seedSession(marketId, "2022-03-01", true, null, sBatch);
        seedSession(marketId, "2022-03-02", true, null, sBatch);
        seedSession(marketId, "2022-03-03", true, null, sBatch);

        // NY session on 2022-03-01 has verified closes_at (21:00Z < 24:00Z), while 2022-03-02 lacks closes_at!
        seedSession(nyMarket, "2022-03-01", true, Instant.parse("2022-03-01T21:00:00Z"), sBatch);
        seedSession(nyMarket, "2022-03-02", true, null, sBatch);

        long pBatch = createBatch("DAILY_CLOSE", LocalDate.parse("2022-03-01"), LocalDate.parse("2022-03-03"));
        seedClose(bistAsset, "2022-03-01", "TRY", "150", pBatch);
        seedClose(bistAsset, "2022-03-02", "TRY", "160", pBatch);
        seedClose(bistAsset, "2022-03-03", "TRY", "170", pBatch);
        seedClose(nyCodeAsset, "2022-03-01", "USD", "50", pBatch);
        seedClose(nyCodeAsset, "2022-03-02", "USD", "52", pBatch);

        // Seed legacy USD execution-currency position on TRY canonical listing (10 shares bought at 10 USD).
        transaction.executeWithoutResult(status -> {
            long legacyPos = jdbc.queryForObject("""
                insert into investment.positions (portfolio_id, asset_id, currency_code, quantity, cost_basis, created_at, updated_at)
                values (?, ?, 'USD', 10, 100, now(), now()) returning id
                """, Long.class, portfolioId, bistAsset);
            jdbc.update("""
                insert into investment.trades (position_id, type, quantity, price, commission, executed_at, updated_at,
                                               post_trade_quantity, post_trade_cost_basis)
                values (?, 'BUY', 10, 10, 0, '2022-03-01T09:00:00Z'::timestamptz, now(), 10, 100)
                """, legacyPos);
        });

        // Seed ECB fixings on 2022-03-01 (with TRY=15, USD=1.10, RUB=120) and 2022-03-02 (TRY=16, USD=1.12, NO RUB!).
        // Intentionally omit 2022-03-03 fixing altogether to test missing expected fixing!
        long fxBatch = createBatch("FX_FIXINGS", LocalDate.parse("2022-03-01"), LocalDate.parse("2022-03-02"));
        seedFx("2022-03-01", Map.of("TRY", "15", "USD", "1.10", "RUB", "120"), fxBatch);
        seedFx("2022-03-02", Map.of("TRY", "16", "USD", "1.12"), fxBatch);

        // In EUR: 2022-03-01 = (10 * 150 TRY) * 1 / 15 = 100 EUR; 2022-03-02 = (10 * 160 TRY) * 1 / 16 = 100 EUR;
        // 2022-03-03 = MISSING_FX!
        var eurSeries = pointsByDate(portfolioController.historicalPortfolioValuation(Long.toString(portfolioId),
            LocalDate.parse("2022-03-01"), LocalDate.parse("2022-03-03"), "EUR"));
        assertValued(eurSeries.get(LocalDate.parse("2022-03-01")), "100", "2022-03-01", LocalDate.parse("2022-03-01"));
        assertValued(eurSeries.get(LocalDate.parse("2022-03-02")), "100", "2022-03-02", LocalDate.parse("2022-03-02"));
        assertMissing(eurSeries.get(LocalDate.parse("2022-03-03")), "MISSING_FX");

        // In RUB: 2022-03-01 = 1500 * 120 / 15 = 12,000 RUB; 2022-03-02 = MISSING_FX (RUB stopped after 2022-03-01!).
        var rubSeries = pointsByDate(portfolioController.historicalPortfolioValuation(Long.toString(portfolioId),
            LocalDate.parse("2022-03-01"), LocalDate.parse("2022-03-02"), "RUB"));
        assertValued(rubSeries.get(LocalDate.parse("2022-03-01")), "12000", "2022-03-01", LocalDate.parse("2022-03-01"));
        assertMissing(rubSeries.get(LocalDate.parse("2022-03-02")), "MISSING_FX");

        // Verify original legacy USD execution currency and trade price were preserved untouched.
        assertThat(jdbc.queryForObject("select currency_code from investment.positions where portfolio_id = ?", String.class, portfolioId))
            .isEqualTo("USD");

        // NY market cutoff test: 2022-03-01 has verified closes_at -> VALUED; 2022-03-02 lacks closes_at in UTC-5 -> MISSING_CALENDAR!
        long nyPortfolio = createPortfolio(owner);
        trades.recordTrade(nyPortfolio, new CreateTradeRequest(BUY, Long.toString(nyCodeAsset), "USD", "2", "50", BigDecimal.ZERO,
            Instant.parse("2022-03-01T15:00:00Z"), "", List.of()));
        var nySeries = pointsByDate(portfolioController.historicalPortfolioValuation(Long.toString(nyPortfolio),
            LocalDate.parse("2022-03-01"), LocalDate.parse("2022-03-02"), "USD"));
        assertValued(nySeries.get(LocalDate.parse("2022-03-01")), "100", "2022-03-01", null);
        assertMissing(nySeries.get(LocalDate.parse("2022-03-02")), "MISSING_CALENDAR");

        // Validation & isolation checks: future date rejected, other owner rejected, archived portfolio rejected.
        assertThatThrownBy(() -> portfolioController.historicalPortfolioValuation(Long.toString(portfolioId), LocalDate.now().plusDays(1),
            LocalDate.now().plusDays(2), "TRY")).isInstanceOf(BadRequestException.class);

        long otherOwner = createUser();
        authenticate(otherOwner);
        assertThatThrownBy(() -> portfolioController.historicalPortfolioValuation(Long.toString(portfolioId), LocalDate.parse("2022-03-01"),
            LocalDate.parse("2022-03-01"), "TRY")).isInstanceOf(NotFoundException.class);

        authenticate(owner);
        portfolios.archivePortfolio(portfolioId);
        assertThatThrownBy(() -> portfolioController.historicalPortfolioValuation(Long.toString(portfolioId), LocalDate.parse("2022-03-01"),
            LocalDate.parse("2022-03-01"), "TRY")).isInstanceOf(NotFoundException.class);
    }

    private static void assertValued(HistoricalValuationSeries.ValuationPoint point, String expectedValue, String expectedOldestPriceDate,
        LocalDate expectedFxDate) {
        assertThat(point.marketValue()).isEqualByComparingTo(expectedValue);
        assertThat(point.pricedMarketValue()).isEqualByComparingTo(expectedValue);
        assertThat(point.positionsValued()).isEqualTo(point.positionsInScope());
        assertThat(point.oldestPriceDate()).isEqualTo(LocalDate.parse(expectedOldestPriceDate));
        assertThat(point.fxRateDate()).isEqualTo(expectedFxDate);
        assertThat(point.missingReasons()).isEmpty();
    }

    private static void assertMissing(HistoricalValuationSeries.ValuationPoint point, String expectedReason) {
        assertThat(point.marketValue()).isNull();
        assertThat(point.pricedMarketValue()).isNull();
        assertThat(point.positionsInScope()).isEqualTo(1);
        assertThat(point.positionsValued()).isZero();
        assertThat(point.oldestPriceDate()).isNull();
        assertThat(point.fxRateDate()).isNull();
        assertThat(point.missingReasons()).containsExactly(expectedReason);
    }

    private static Map<LocalDate, HistoricalValuationSeries.ValuationPoint> pointsByDate(HistoricalValuationSeries series) {
        return series.points().stream().collect(Collectors.toMap(HistoricalValuationSeries.ValuationPoint::date, Function.identity()));
    }

    private void recordTrade(long assetId, Trade.Type type, String quantity, String price, String executedAt) {
        trades.recordTrade(portfolioId, new CreateTradeRequest(type, Long.toString(assetId), "TRY", quantity, price, BigDecimal.ZERO,
            Instant.parse(executedAt), "note", List.of()));
    }

    private long findPosition(long targetPortfolio, long targetAsset) {
        return jdbc.queryForObject("select id from investment.positions where portfolio_id = ? and asset_id = ?", Long.class,
            targetPortfolio, targetAsset);
    }

    private long createUser() {
        long id = transaction.execute(status -> jdbc.queryForObject("""
            insert into account.users (email, password, is_enabled) values (?, 'unused', true) returning id
            """, Long.class, UUID.randomUUID() + "@example.test"));
        userIds.add(id);
        return id;
    }

    private long createPortfolio(long userId) {
        long id = transaction.execute(status -> jdbc.queryForObject("""
            insert into investment.portfolios (name, user_id, archived, created_at, updated_at)
            values ('HV fixture', ?, false, now(), now()) returning id
            """, Long.class, userId));
        portfolioIds.add(id);
        return id;
    }

    private long createMarket(String code, String timezone) {
        long id = transaction.execute(status -> jdbc.queryForObject("""
            insert into market.markets (name, code, type, timezone, is_active, created_at, updated_at)
            values (?, ?, 'STOCK_EXCHANGE', ?, true, now(), now()) returning id
            """, Long.class, code, code, timezone));
        marketIds.add(id);
        return id;
    }

    private long createAsset(long mId, String code, String quoteCurrency, LocalDate listedFrom, LocalDate listedUntil) {
        var uniqueSymbol = code + "-" + UUID.randomUUID().toString().substring(0, 5).toUpperCase();
        // Keep exact symbol if unused, else unique.
        long id = transaction.execute(status -> jdbc.queryForObject("""
            insert into market.assets (name, symbol, type, market_id, is_active, quote_currency_code, new_entry_enabled,
                                       listed_from, listed_until, created_at, updated_at)
            values (?, ?, 'STOCK', ?, true, ?, true, ?, ?, now(), now()) returning id
            """, Long.class, code, code, mId, quoteCurrency, listedFrom, listedUntil));
        assetIds.add(id);
        return id;
    }

    private long createBatch(String dataset, LocalDate firstDate, LocalDate lastDate) {
        long id = transaction.execute(status -> jdbc.queryForObject("""
            insert into market.data_import_batches
                (dataset, source, source_scope, source_ref, source_sha256, retrieved_at, first_date, last_date, mapping_revision)
            values (?, 'TEST', 'TEST', 'test-ref', repeat('a', 64), now(), ?, ?, 'v1') returning id
            """, Long.class, dataset, firstDate, lastDate));
        batchIds.add(id);
        return id;
    }

    private void seedSession(long mId, String date, boolean isOpen, Instant closesAt, long batchId) {
        Instant opensAt = closesAt == null ? null : closesAt.minusSeconds(3600 * 6);
        transaction.executeWithoutResult(status -> jdbc.update("""
            insert into market.market_sessions (market_id, trading_date, is_open, opens_at, closes_at, calendar_ref, import_batch_id)
            values (?, ?::date, ?, ?, ?, 'test-cal', ?)
            """, mId, date, isOpen, opensAt == null ? null : java.sql.Timestamp.from(opensAt),
            closesAt == null ? null : java.sql.Timestamp.from(closesAt), batchId));
    }

    private void seedClose(long aId, String date, String currency, String price, long batchId) {
        transaction.executeWithoutResult(status -> jdbc.update("""
            insert into market.asset_daily_prices (asset_id, trading_date, currency_code, close_price, import_batch_id)
            values (?, ?::date, ?, ?::numeric, ?)
            """, aId, date, currency, price, batchId));
    }

    private void seedFx(String fixingDate, Map<String, String> rates, long batchId) {
        var date = LocalDate.parse(fixingDate);
        fxDates.add(date);
        transaction.executeWithoutResult(status -> {
            jdbc.update("insert into public.fx_daily_fixings (fixing_date, import_batch_id) values (?, ?)", date, batchId);
            rates.forEach((code, rate) -> jdbc.update(
                "insert into public.fx_daily_rates (fixing_date, currency_code, rate_per_eur) values (?, ?, ?::numeric)", date, code,
                rate));
        });
    }

    private static void authenticate(long id) {
        var user = new User("fixture@example.test", "unused");
        user.setId(id);
        SecurityContextHolder.getContext().setAuthentication(UsernamePasswordAuthenticationToken.authenticated(user, null, List.of()));
    }
}
