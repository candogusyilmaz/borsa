package dev.canverse.stocks.investment.action;

import static dev.canverse.stocks.investment.trade.Trade.Type.BUY;
import static dev.canverse.stocks.investment.trade.Trade.Type.SELL;
import static org.assertj.core.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import dev.canverse.stocks.account.auth.TokenService;
import dev.canverse.stocks.account.user.User;
import dev.canverse.stocks.common.BadRequestException;
import dev.canverse.stocks.common.NotFoundException;
import dev.canverse.stocks.investment.portfolio.PortfolioReportingService;
import dev.canverse.stocks.investment.portfolio.PortfolioService;
import dev.canverse.stocks.investment.position.SessionProfit;
import dev.canverse.stocks.investment.position.SessionProfitReader;
import dev.canverse.stocks.investment.trade.CreateTradeRequest;
import dev.canverse.stocks.investment.trade.Trade;
import dev.canverse.stocks.investment.trade.TradeResponse;
import dev.canverse.stocks.investment.trade.TradeService;
import dev.canverse.stocks.investment.trade.TradeViewRepository;
import jakarta.persistence.EntityManager;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.support.TransactionTemplate;

@SpringBootTest
@AutoConfigureMockMvc
class CorporateActionReplayTests {
    private static final Instant AUG_20 = Instant.parse("2023-08-20T10:00:00Z");
    private static final Instant AUG_25_OPEN = Instant.parse("2023-08-25T06:40:00Z");
    private static final Instant AUG_30 = Instant.parse("2023-08-30T12:00:00Z");

    @Autowired
    private JdbcTemplate jdbc;
    @Autowired
    private EntityManager entityManager;
    @Autowired
    private TransactionTemplate transaction;
    @Autowired
    private TradeService trades;
    @Autowired
    private TradeViewRepository tradeViews;
    @Autowired
    private PortfolioService portfolios;
    @Autowired
    private PortfolioReportingService reports;
    @Autowired
    private CorporateActionService actions;
    @Autowired
    private MockMvc mvc;
    @Autowired
    private TokenService tokens;
    @Autowired
    private SessionProfitReader sessionProfit;

    private final List<Long> userIds = new ArrayList<>();
    private final List<Long> portfolioIds = new ArrayList<>();
    private final List<Long> assetIds = new ArrayList<>();
    private final List<Long> marketIds = new ArrayList<>();
    private long owner;
    private long portfolioId;
    private String marketCode;
    private String symbol;
    private long assetId;

    @BeforeEach
    void setUp() {
        owner = createUser();
        portfolioId = createPortfolio(owner);
        marketCode = "M-" + UUID.randomUUID().toString().substring(0, 8).toUpperCase();
        symbol = "S-" + UUID.randomUUID().toString().substring(0, 8).toUpperCase();
        transaction.executeWithoutResult(status -> {
            long mId = jdbc.queryForObject("""
                insert into market.markets (name, code, type, timezone, is_active, created_at, updated_at)
                values (?, ?, 'STOCK_EXCHANGE', 'Europe/Istanbul', true, now(), now()) returning id
                """, Long.class, marketCode, marketCode);
            marketIds.add(mId);
            assetId = jdbc.queryForObject(
                """
                    insert into market.assets (name, symbol, type, market_id, is_active, quote_currency_code, new_entry_enabled, created_at, updated_at)
                    values (?, ?, 'STOCK', ?, true, 'TRY', true, now(), now()) returning id
                    """,
                Long.class, symbol, symbol, mId);
            assetIds.add(assetId);
        });
        authenticate(owner);
    }

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
        transaction.executeWithoutResult(status -> {
            for (var pId : portfolioIds) {
                jdbc.update("""
                    delete from investment.position_split_adjustments s using investment.positions p
                    where s.position_id = p.id and p.portfolio_id = ?
                    """, pId);
                jdbc.update(
                    "delete from investment.trades t using investment.positions p where t.position_id = p.id and p.portfolio_id = ?", pId);
                jdbc.update("delete from investment.positions where portfolio_id = ?", pId);
                jdbc.update("delete from investment.portfolios where id = ?", pId);
            }
            for (var aId : assetIds) {
                jdbc.update("delete from market.asset_quotes where asset_id = ?", aId);
                jdbc.update("delete from market.asset_action_coverage where asset_id = ?", aId);
                jdbc.update("delete from market.asset_actions where asset_id = ?", aId);
                jdbc.update("delete from market.assets where id = ?", aId);
            }
            for (var mId : marketIds) {
                jdbc.update("delete from market.markets where id = ?", mId);
            }
            for (var uId : userIds) {
                jdbc.update("delete from account.users where id = ?", uId);
            }
        });
    }

    @Test
    void confirmedSplitRestatesDownstreamProjectionsIdempotentlyAndHandlesEqualInstantOrder() {
        trade(BUY, "10", "100", AUG_20);
        // Same-instant post-split sale of 5 units at 55 right at AUG_25_OPEN requires adjustment to run before equal-time trade.
        var action = actions.recordAction(marketCode, symbol, LocalDate.parse("2023-08-25"), AUG_25_OPEN, AssetAction.Kind.SPLIT, 1L, 2L,
            "https://www.kap.org.tr/tr/Bildirim/1188719");

        long posId = positionId();
        var preview = actions.previewAdjustment(owner, posId, action.id());
        assertThat(preview.status()).isEqualTo(CorporateActionService.PreviewStatus.ELIGIBLE);
        assertThat(preview.quantityBefore()).isEqualByComparingTo("10");
        assertThat(preview.quantityAfter()).isEqualByComparingTo("20");
        assertThat(preview.costBasisBefore()).isEqualByComparingTo("1000");
        assertThat(preview.costBasisAfter()).isEqualByComparingTo("1000");

        actions.applyAdjustment(owner, posId, action.id(), "stmt:2023-08-29");
        assertBalance("20", "1000");

        var persistedRowsSql = """
            select to_jsonb(p)::text || to_jsonb(t)::text || to_jsonb(s)::text
            from investment.positions p join investment.trades t on t.position_id = p.id
            join investment.position_split_adjustments s on s.position_id = p.id where p.id = ?
            """;
        var persistedRows = jdbc.queryForObject(persistedRowsSql, String.class, posId);
        actions.applyAdjustment(owner, posId, action.id(), "stmt:duplicate");
        assertThat(jdbc.queryForObject(persistedRowsSql, String.class, posId)).isEqualTo(persistedRows);
        assertThat(tradeViews.listTrades(owner, portfolioId)).hasSize(1);

        // Equal-timestamp trade at AUG_25_OPEN uses post-split quantity (20) and average cost (50).
        trade(SELL, "5", "55", AUG_25_OPEN);
        assertBalance("15", "750");
        assertThat(profitAt(AUG_25_OPEN)).isEqualByComparingTo("25");

        // Undo post-split sale restores post-split balance.
        var latest = tradeViews.listTrades(owner, portfolioId).stream().filter(TradeResponse::latestRecorded).findFirst().orElseThrow();
        trades.undoLatestTrade(portfolioId, Long.parseLong(latest.id()));
        assertBalance("20", "1000");

        // Undo pre-split buy is rejected because it invalidates the confirmed split anchor.
        var initialBuy = tradeViews.listTrades(owner, portfolioId).getFirst();
        assertThatThrownBy(() -> trades.undoLatestTrade(portfolioId, Long.parseLong(initialBuy.id())))
            .isInstanceOf(BadRequestException.class)
            .hasMessageContaining("reconciliation");
        assertBalance("20", "1000");
    }

    @Test
    void backdatedAnchorInvalidationRollbackCorrectionAndDateOnlyAmbiguityRulesHold() {
        trade(BUY, "10", "100", AUG_20);
        var split = actions.recordAction(marketCode, symbol, LocalDate.parse("2023-08-25"), AUG_25_OPEN, AssetAction.Kind.SPLIT, 1L, 2L,
            "ref:split");
        long posId = positionId();
        actions.applyAdjustment(owner, posId, split.id(), "ref:confirm");
        trade(SELL, "15", "60", AUG_30);
        assertBalance("5", "250");

        // Backdated pre-split buy that alters pre-split quantity is rejected.
        assertThatThrownBy(() -> trade(BUY, "2", "90", Instant.parse("2023-08-21T10:00:00Z"))).isInstanceOf(BadRequestException.class)
            .hasMessageContaining("reconciliation");
        assertBalance("5", "250");

        // Removing the split when downstream sale sold 15 (> 10 pre-split) fails and rolls back.
        assertThatThrownBy(() -> actions.removeAdjustment(owner, posId, split.id())).isInstanceOf(IllegalArgumentException.class);
        assertBalance("5", "250");

        // Updating action ratio to 3:1 revalidates and updates anchors + downstream sale profit atomically.
        actions.updateAction(split.id(), AUG_25_OPEN, AssetAction.Kind.SPLIT, 1L, 3L, "ref:revised-3-for-1");
        assertBalance("15", "500");
        assertThat(profitAt(AUG_30)).isEqualByComparingTo("400");

        // Date-only action coinciding with a same-date trade is reported as AMBIGUOUS_ORDERING.
        var sep10Action = actions.recordAction(marketCode, symbol, LocalDate.parse("2023-08-30"), null, AssetAction.Kind.SPLIT, 1L, 2L,
            "ref:date-only");
        var ambiguous = actions.previewAdjustment(owner, posId, sep10Action.id());
        assertThat(ambiguous.status()).isEqualTo(CorporateActionService.PreviewStatus.AMBIGUOUS_ORDERING);
        assertThatThrownBy(() -> actions.applyAdjustment(owner, posId, sep10Action.id(), "ref:fail"))
            .isInstanceOf(BadRequestException.class)
            .hasMessageContaining("Ambiguous event ordering");

        assertThat(actions.listCandidatePositionIds(split.id())).containsExactly(posId);
        assertThat(actions.previewAdjustment(owner, posId, split.id()).status())
            .isEqualTo(CorporateActionService.PreviewStatus.ALREADY_APPLIED);
    }

    @Test
    void enforcesAssetEqualityOwnershipLockingRollbackAndSessionProfitCompatibility() throws Exception {
        trade(BUY, "100", "10", AUG_20);
        long posId = positionId();

        // Wrong asset association fails both in service and DB composite FK.
        long otherAssetId = transaction.execute(status -> {
            var code = "O-" + UUID.randomUUID().toString().substring(0, 8).toUpperCase();
            long id = jdbc.queryForObject(
                """
                    insert into market.assets (name, symbol, type, market_id, is_active, quote_currency_code, new_entry_enabled, created_at, updated_at)
                    values (?, ?, 'STOCK', ?, true, 'TRY', true, now(), now()) returning id
                    """,
                Long.class, code, code, marketIds.getFirst());
            assetIds.add(id);
            return id;
        });
        var otherSymbol = jdbc.queryForObject("select symbol from market.assets where id = ?", String.class, otherAssetId);
        var wrongAssetAction = actions.recordAction(marketCode, otherSymbol, LocalDate.parse("2023-08-25"), AUG_25_OPEN,
            AssetAction.Kind.SPLIT, 1L, 2L, "ref:other");
        assertThatThrownBy(() -> actions.applyAdjustment(owner, posId, wrongAssetAction.id(), "ref:wrong"))
            .isInstanceOf(BadRequestException.class);
        assertThatThrownBy(() -> jdbc.update(
            """
                insert into investment.position_split_adjustments (position_id, action_id, asset_id, quantity_before, quantity_after, confirmation_ref)
                values (?, ?, ?, 100, 200, 'fk-violation')
                """,
            posId, wrongAssetAction.id(), assetId)).isInstanceOf(DataIntegrityViolationException.class);

        // Reverse split 1-for-10: 100 -> 10. If a post-action sale already sold 20 shares before confirmation, apply rolls back!
        trade(SELL, "20", "12", AUG_30);
        var reverse = actions.recordAction(marketCode, symbol, LocalDate.parse("2023-08-25"), AUG_25_OPEN, AssetAction.Kind.REVERSE_SPLIT,
            10L, 1L, "ref:rev");
        assertThatThrownBy(() -> actions.applyAdjustment(owner, posId, reverse.id(), "ref:rollback"))
            .isInstanceOf(IllegalArgumentException.class);
        assertBalance("80", "800");
        assertThat(
            jdbc.queryForObject("select count(*) from investment.position_split_adjustments where position_id = ?", Integer.class, posId))
            .isZero();

        // Undo the 20-share sale so 100 shares are held, then race applyAdjustment (100 -> 10) with a concurrent SELL of 15 shares!
        var sale = tradeViews.listTrades(owner, portfolioId).stream().filter(TradeResponse::latestRecorded).findFirst().orElseThrow();
        trades.undoLatestTrade(portfolioId, Long.parseLong(sale.id()));
        var ready = new CountDownLatch(2);
        var start = new CountDownLatch(1);
        Callable<Boolean> applyCall = () -> {
            ready.countDown();
            assertThat(start.await(10, TimeUnit.SECONDS)).isTrue();
            try {
                actions.applyAdjustment(owner, posId, reverse.id(), "ref:race");
                return true;
            } catch (RuntimeException ex) {
                return false;
            }
        };
        Callable<Boolean> sellCall = () -> {
            authenticate(owner);
            ready.countDown();
            try {
                assertThat(start.await(10, TimeUnit.SECONDS)).isTrue();
                trade(SELL, "15", "100", AUG_30);
                return true;
            } catch (RuntimeException ex) {
                return false;
            } finally {
                SecurityContextHolder.clearContext();
            }
        };
        try (var pool = Executors.newFixedThreadPool(2)) {
            var f1 = pool.submit(applyCall);
            var f2 = pool.submit(sellCall);
            assertThat(ready.await(10, TimeUnit.SECONDS)).isTrue();
            start.countDown();
            // Exactly one succeeds under the portfolio lock because 10 post-reverse shares cannot cover a 15-share sale.
            assertThat(List.of(f1.get(10, TimeUnit.SECONDS), f2.get(10, TimeUnit.SECONDS))).containsExactlyInAnyOrder(true, false);
        }

        // Ensure reverse split is applied cleanly (if sell won the race, undo sell and apply reverse).
        authenticate(owner);
        if (jdbc.queryForObject("select count(*) from investment.position_split_adjustments where position_id = ?", Integer.class,
            posId) == 0) {
            var s = tradeViews.listTrades(owner, portfolioId).stream().filter(TradeResponse::latestRecorded).findFirst().orElseThrow();
            trades.undoLatestTrade(portfolioId, Long.parseLong(s.id()));
            actions.applyAdjustment(owner, posId, reverse.id(), "ref:after-race");
        }
        assertBalance("10", "1000");

        // Ownership isolation: another user cannot remove or apply adjustments on owner's position.
        long otherUser = createUser();
        assertThatThrownBy(() -> actions.removeAdjustment(otherUser, posId, reverse.id())).isInstanceOf(NotFoundException.class);

        // SessionProfit: pre-split clean window uses 100 shares; crossing window is null; post-split clean window uses 10 shares!
        var preWindow = new SessionProfit.Window(marketCode, LocalDate.parse("2023-08-22"), Instant.parse("2023-08-21T15:10:00Z"),
            Instant.parse("2023-08-22T15:10:00Z"));
        var preMarks = Map.of(Long.toString(assetId),
            new SessionProfitReader.Marks(new BigDecimal("10"), new BigDecimal("11"), Instant.parse("2023-08-22T15:10:00Z")));
        assertThat(sessionProfit.read(owner, List.of(portfolioId), "TRY", preWindow, preMarks).get(Long.toString(posId)).sessionProfit())
            .isEqualByComparingTo("100");

        var crossingWindow = new SessionProfit.Window(marketCode, LocalDate.parse("2023-08-25"), Instant.parse("2023-08-24T15:10:00Z"),
            Instant.parse("2023-08-25T15:10:00Z"));
        var crossingMarks = Map.of(Long.toString(assetId),
            new SessionProfitReader.Marks(new BigDecimal("10"), new BigDecimal("100"), Instant.parse("2023-08-25T15:10:00Z")));
        assertThat(sessionProfit.read(owner, List.of(portfolioId), "TRY", crossingWindow, crossingMarks).get(Long.toString(posId)))
            .isNull();

        var postWindow = new SessionProfit.Window(marketCode, LocalDate.parse("2023-08-28"), Instant.parse("2023-08-25T15:10:00Z"),
            Instant.parse("2023-08-28T15:10:00Z"));
        var postMarks = Map.of(Long.toString(assetId),
            new SessionProfitReader.Marks(new BigDecimal("100"), new BigDecimal("105"), Instant.parse("2023-08-28T15:10:00Z")));
        assertThat(sessionProfit.read(owner, List.of(portfolioId), "TRY", postWindow, postMarks).get(Long.toString(posId)).sessionProfit())
            .isEqualByComparingTo("50");

        // Archived portfolio rejects adjustments.
        portfolios.archivePortfolio(portfolioId);
        assertThatThrownBy(() -> actions.removeAdjustment(owner, posId, reverse.id())).isInstanceOf(BadRequestException.class);
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void serializesActionUpdateAndConfirmationInEitherOrder(boolean updateFirst) throws Exception {
        trade(BUY, "100", "10", AUG_20);
        long position = jdbc.queryForObject("select id from investment.positions where portfolio_id = ?", Long.class, portfolioId);
        var day = LocalDate.parse("2023-08-25");
        var split = actions.recordAction(marketCode, symbol, day, AUG_25_OPEN, AssetAction.Kind.SPLIT, 1L, 2L, "ref:original");
        Runnable update = () -> actions.updateAction(split.id(), AUG_25_OPEN, AssetAction.Kind.SPLIT, 1L, 3L, "ref:updated");
        Runnable confirm = () -> actions.applyAdjustment(owner, position, split.id(), "ref:confirmed");
        var firstApplied = new CompletableFuture<Integer>();
        var secondStarted = new CompletableFuture<Integer>();
        var commitFirst = new CountDownLatch(1);

        try (var executor = Executors.newFixedThreadPool(2)) {
            var first = executor.submit(() -> transaction.executeWithoutResult(status -> {
                int pid = jdbc.queryForObject("select pg_backend_pid()", Integer.class);
                (updateFirst ? update : confirm).run();
                firstApplied.complete(pid);
                try {
                    assertThat(commitFirst.await(12, TimeUnit.SECONDS)).isTrue();
                } catch (InterruptedException ex) {
                    Thread.currentThread().interrupt();
                    throw new IllegalStateException(ex);
                }
            }));
            try {
                int firstPid = firstApplied.get(8, TimeUnit.SECONDS);
                var second = executor.submit(() -> transaction.executeWithoutResult(status -> {
                    jdbc.execute("set local lock_timeout = '10s'");
                    secondStarted.complete(jdbc.queryForObject("select pg_backend_pid()", Integer.class));
                    (updateFirst ? confirm : update).run();
                }));
                int secondPid = secondStarted.get(5, TimeUnit.SECONDS);
                boolean blockedByFirst = waitsFor(firstPid, secondPid, second);
                commitFirst.countDown();
                first.get(8, TimeUnit.SECONDS);
                second.get(8, TimeUnit.SECONDS);
                assertThat(blockedByFirst).as("competing action workflow waited for the first transaction").isTrue();
            } finally {
                commitFirst.countDown();
            }
        }

        assertBalance("300", "1000");
        assertSplitAnchors(position, "100.000000000000000000", "300.000000000000000000");
        assertThatThrownBy(() -> actions.updateAction(split.id(), AUG_25_OPEN, AssetAction.Kind.REVERSE_SPLIT, 3L, 1L, "ref:invalid"))
            .isInstanceOf(IllegalArgumentException.class);
        assertBalance("300", "1000");
        assertSplitAnchors(position, "100.000000000000000000", "300.000000000000000000");
        assertThat(jdbc.queryForObject("select new_units from market.asset_actions where id = ?", Long.class, split.id())).isEqualTo(3);

        trade(BUY, "1", "10", AUG_30);
        assertBalance("301", "1010");
        actions.recomputeAdjustment(owner, position, split.id(), "ref:recompute");
        assertSplitAnchors(position, "100.000000000000000000", "300.000000000000000000");
        assertThat(jdbc.queryForObject("select confirmation_ref from investment.position_split_adjustments where position_id = ?",
            String.class, position)).isEqualTo("ref:recompute");
        actions.removeAdjustment(owner, position, split.id());
        assertBalance("101", "1010");
        assertThat(jdbc.queryForObject("select count(*) from investment.position_split_adjustments where position_id = ?", Integer.class,
            position)).isZero();
    }

    @Test
    void tradeRecordingAndUndoCanFinishWhileAnActionUpdateWaitsForThePortfolio() throws Exception {
        trade(BUY, "100", "10", AUG_20);
        long position = positionId();
        var day = LocalDate.parse("2023-08-25");
        var split = actions.recordAction(marketCode, symbol, day, AUG_25_OPEN, AssetAction.Kind.SPLIT, 1L, 2L, "ref:initial");
        actions.applyAdjustment(owner, position, split.id(), "ref:confirmed");

        var updaterStarted = new CompletableFuture<Integer>();
        try (var executor = Executors.newSingleThreadExecutor()) {
            var updater = transaction.execute(status -> {
                jdbc.execute("set local lock_timeout = '5s'");
                jdbc.queryForObject("select id from investment.portfolios where id = ? for update", Long.class, portfolioId);
                int portfolioLockPid = jdbc.queryForObject("select pg_backend_pid()", Integer.class);
                var job = executor.submit(() -> transaction.executeWithoutResult(updating -> {
                    jdbc.execute("set local lock_timeout = '10s'");
                    updaterStarted.complete(jdbc.queryForObject("select pg_backend_pid()", Integer.class));
                    actions.updateAction(split.id(), AUG_25_OPEN, AssetAction.Kind.SPLIT, 1L, 3L, "ref:updated");
                }));
                try {
                    assertThat(waitsFor(portfolioLockPid, updaterStarted.get(5, TimeUnit.SECONDS), job)).isTrue();
                } catch (Exception ex) {
                    throw new IllegalStateException(ex);
                }
                trade(BUY, "2", "10", AUG_30);
                entityManager.flush();
                assertBalance("202", "1020");
                var latest = tradeViews.listTrades(owner, portfolioId)
                    .stream()
                    .filter(TradeResponse::latestRecorded)
                    .findFirst()
                    .orElseThrow();
                trades.undoLatestTrade(portfolioId, Long.parseLong(latest.id()));
                trade(BUY, "1", "10", AUG_30);
                entityManager.flush();
                assertBalance("201", "1010");
                return job;
            });
            updater.get(8, TimeUnit.SECONDS);
        }
        assertBalance("301", "1010");
        assertSplitAnchors(position, "100.000000000000000000", "300.000000000000000000");
    }

    @Test
    void marketTermCorrectionsPreserveConfirmationEvidenceAndRespectArchivedPortfolios() {
        trade(BUY, "2", "10", AUG_20);
        var date = LocalDate.parse("2023-08-25");
        var action = actions.recordAction(marketCode, symbol, date, AUG_25_OPEN, AssetAction.Kind.SPLIT, 1L, 2L, "ref:market");
        long position = positionId();
        actions.applyAdjustment(owner, position, action.id(), "ref:broker-entitlement");
        var confirmationSql = """
            select confirmed_at::text || '|' || confirmation_ref from investment.position_split_adjustments where position_id = ?
            """;
        var evidence = jdbc.queryForObject(confirmationSql, String.class, position);

        actions.updateAction(action.id(), AUG_25_OPEN, AssetAction.Kind.SPLIT, 1L, 3L, "ref:market-correction");
        assertBalance("6", "20");
        assertThat(jdbc.queryForObject(confirmationSql, String.class, position)).isEqualTo(evidence);

        portfolios.archivePortfolio(portfolioId);
        assertThatThrownBy(() -> actions.updateAction(action.id(), AUG_25_OPEN, AssetAction.Kind.SPLIT, 1L, 4L, "ref:third"))
            .isInstanceOf(BadRequestException.class)
            .hasMessageContaining("archived");
        var revisedReference = actions.updateAction(action.id(), AUG_25_OPEN, AssetAction.Kind.SPLIT, 1L, 3L, "ref:clearer-source");
        assertThat(revisedReference.sourceRef()).isEqualTo("ref:clearer-source");
        assertBalance("6", "20");
        assertThat(jdbc.queryForObject(confirmationSql, String.class, position)).isEqualTo(evidence);
    }

    @Test
    void verifiedActionAndCoverageCanBeRecordedIdempotently() {
        var from = LocalDate.parse("2023-08-01");
        var until = LocalDate.parse("2023-09-01");
        var date = LocalDate.parse("2023-08-25");
        var action = actions.recordAction(marketCode, symbol, date, AUG_25_OPEN, AssetAction.Kind.SPLIT, 1L, 2L, "ref:terms");
        assertThat(actions.recordAction(marketCode, symbol, date, AUG_25_OPEN, AssetAction.Kind.SPLIT, 1L, 2L, "ref:repeat"))
            .isEqualTo(action);
        assertThatThrownBy(() -> actions.recordCoverage(marketCode, symbol, until, from, "ref:coverage"))
            .isInstanceOf(BadRequestException.class);

        actions.recordCoverage(marketCode, symbol, from, until, "ref:coverage");
        var coverageSql = "select to_jsonb(c)::text from market.asset_action_coverage c where asset_id = ?";
        var review = jdbc.queryForObject(coverageSql, String.class, assetId);
        assertThat(review).contains(from.toString(), until.toString(), "ref:coverage");
        actions.recordCoverage(marketCode, symbol, from, until, "ref:coverage");
        assertThat(jdbc.queryForObject(coverageSql, String.class, assetId)).isEqualTo(review);
    }

    @Test
    void splitAdjustmentApiChecksAuthenticationOwnershipAndInputBeforeChangingTheLedger() throws Exception {
        trade(BUY, "2.125", "16", AUG_20);
        long position = positionId();
        var action = actions.recordAction(marketCode, symbol, LocalDate.parse("2023-08-25"), AUG_25_OPEN, AssetAction.Kind.SPLIT, 1L, 2L,
            "ref:market");
        var path = "/api/positions/" + position + "/split-adjustments/" + action.id();
        var previewPath = path + "/preview";
        var ownerToken = bearerToken(owner);
        var otherToken = bearerToken(createUser());
        var evidence = "{\"confirmationRef\":\"ref:broker\",\"userId\":" + owner + "}";
        SecurityContextHolder.clearContext();

        mvc.perform(get(previewPath)).andExpect(status().isUnauthorized());
        mvc.perform(post(path).contentType(MediaType.APPLICATION_JSON).content(evidence)).andExpect(status().isUnauthorized());
        mvc.perform(delete(path)).andExpect(status().isUnauthorized());
        mvc.perform(get(previewPath).header(HttpHeaders.AUTHORIZATION, otherToken)).andExpect(status().isNotFound());
        mvc.perform(post(path).header(HttpHeaders.AUTHORIZATION, otherToken).contentType(MediaType.APPLICATION_JSON).content(evidence))
            .andExpect(status().isNotFound());
        mvc.perform(post(path).header(HttpHeaders.AUTHORIZATION, ownerToken).contentType(MediaType.APPLICATION_JSON).content("{}"))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$['invalid-params'][0].field").value("confirmationRef"));
        assertBalance("2.125", "34");

        mvc.perform(get(previewPath).header(HttpHeaders.AUTHORIZATION, ownerToken))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.status").value("ELIGIBLE"))
            .andExpect(jsonPath("$.detail").doesNotHaveJsonPath())
            .andExpect(jsonPath("$.quantityAfter").value("4.25"))
            .andExpect(jsonPath("$.costBasisAfter").value("34.000000000000000000"));
        mvc.perform(post(path).header(HttpHeaders.AUTHORIZATION, ownerToken).contentType(MediaType.APPLICATION_JSON).content(evidence))
            .andExpect(status().isNoContent());
        assertBalance("4.25", "34");
        mvc.perform(get(previewPath).header(HttpHeaders.AUTHORIZATION, ownerToken))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.status").value("ALREADY_APPLIED"));
        mvc.perform(delete(path).header(HttpHeaders.AUTHORIZATION, otherToken)).andExpect(status().isNotFound());
        mvc.perform(delete(path).header(HttpHeaders.AUTHORIZATION, ownerToken)).andExpect(status().isNoContent());
        assertBalance("2.125", "34");

        authenticate(owner);
        portfolios.archivePortfolio(portfolioId);
        SecurityContextHolder.clearContext();
        mvc.perform(get(previewPath).header(HttpHeaders.AUTHORIZATION, ownerToken))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.status").value("ARCHIVED_PORTFOLIO"))
            .andExpect(jsonPath("$.quantityAfter").doesNotHaveJsonPath());
        mvc.perform(post(path).header(HttpHeaders.AUTHORIZATION, ownerToken).contentType(MediaType.APPLICATION_JSON).content(evidence))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.detail").value("Cannot modify an archived portfolio."));
        assertBalance("2.125", "34");
    }

    private String bearerToken(long userId) {
        var email = jdbc.queryForObject("select email from account.users where id = ?", String.class, userId);
        return "Bearer " + tokens.createAccessToken(new User(email, "unused")).token();
    }

    @Test
    void currentMarkNeedsCompatibleUnitsAndAnUnresolvedSaleCannotProveClosure() {
        var date = LocalDate.parse("2023-08-25");
        var asOf = Instant.parse("2023-08-25T14:00:00Z");
        trade(BUY, "2", "20", AUG_20);
        var action = actions.recordAction(marketCode, symbol, date, AUG_25_OPEN, AssetAction.Kind.SPLIT, 1L, 2L, "verified:split");
        insertQuote();
        assertThat(reports.currentPositions(owner, List.of(portfolioId), asOf).getFirst().marketValue()).isNull();

        actions.applyAdjustment(owner, positionId(), action.id(), "confirmed:split");
        assertThat(reports.currentPositions(owner, List.of(portfolioId), asOf).getFirst().marketValue()).isNull();
        qualifyQuote("2023-08-25T06:39:00Z");
        assertThat(reports.currentPositions(owner, List.of(portfolioId), asOf).getFirst().marketValue()).isNull();
        qualifyQuote("2023-08-25T11:00:00Z");
        assertThat(reports.currentPositions(owner, List.of(portfolioId), asOf).getFirst().marketValue()).isEqualByComparingTo("56");
        assertThat(reports.currentPositions(createUser(), List.of(portfolioId), asOf)).isEmpty();

        actions.removeAdjustment(owner, positionId(), action.id());
        trade(SELL, "2", "14", Instant.parse("2023-08-25T12:00:00Z"));
        assertBalance("0", "0");
        var uncertain = reports.getPortfolio(owner, portfolioId).valuations().getFirst();
        assertThat(uncertain.openPositionCount()).isEqualTo(1);
        assertThat(uncertain.valuedPositionCount()).isZero();
        assertThat(uncertain.pricedMarketValue()).isNull();
        assertThat(reports.listOpenPositions(owner, portfolioId).positions()).isEmpty();
    }

    @Test
    void aReopenedHoldingUsesNewUnitsWhenItWasClosedAtAnEarlierAction() {
        trade(BUY, "3", "10", AUG_20);
        trade(SELL, "3", "11", Instant.parse("2023-08-22T11:00:00Z"));
        actions.recordAction(marketCode, symbol, LocalDate.parse("2023-08-25"), AUG_25_OPEN, AssetAction.Kind.SPLIT, 1L, 2L,
            "verified:split");
        trade(BUY, "2.5", "13", Instant.parse("2023-08-25T10:00:00Z"));
        var asOf = Instant.parse("2023-08-25T14:00:00Z");
        assertThat(reports.currentPositions(owner, List.of(portfolioId), asOf).getFirst().marketValue()).isNull();
        insertQuote();
        qualifyQuote("2023-08-25T11:00:00Z");
        assertThat(reports.currentPositions(owner, List.of(portfolioId), asOf).getFirst().marketValue()).isEqualByComparingTo("35");
    }

    private void insertQuote() {
        transaction.executeWithoutResult(status -> jdbc.update("""
            insert into market.asset_quotes(asset_id,currency_code,last,updated_at) values (?,'TRY',14,'2023-08-25 11:00:00')
            """, assetId));
    }

    private void qualifyQuote(String observedAt) {
        transaction.executeWithoutResult(status -> jdbc.update("""
            update market.asset_quotes
              set observed_at=?::timestamptz,session_date='2023-08-25',observation_kind='INTRADAY',observation_source='synthetic'
            where asset_id=?
            """, observedAt, assetId));
    }

    private boolean waitsFor(int blocker, int waiter, Future<?> job) throws InterruptedException {
        var deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
        while (!job.isDone() && System.nanoTime() < deadline) {
            if (Boolean.TRUE.equals(jdbc.queryForObject("select ? = any(pg_blocking_pids(?))", Boolean.class, blocker, waiter))) {
                return true;
            }
            Thread.sleep(10);
        }
        return false;
    }

    private void assertSplitAnchors(long position, String before, String after) {
        assertThat(jdbc.queryForObject("""
            select quantity_before::text || '/' || quantity_after::text
            from investment.position_split_adjustments where position_id = ?
            """, String.class, position)).isEqualTo(before + "/" + after);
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
            values ('Replay fixture', ?, false, now(), now()) returning id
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
        trades.recordTrade(portfolioId,
            new CreateTradeRequest(type, Long.toString(assetId), "TRY", quantity, price, BigDecimal.ZERO, at, "note", List.of()));
    }

    private long positionId() {
        return jdbc.queryForObject("select id from investment.positions where portfolio_id = ? and asset_id = ?", Long.class, portfolioId,
            assetId);
    }

    private void assertBalance(String quantity, String basis) {
        jdbc.queryForObject("select quantity, cost_basis from investment.positions where id = ?", (rs, index) -> {
            assertThat(rs.getBigDecimal("quantity")).isEqualByComparingTo(quantity);
            assertThat(rs.getBigDecimal("cost_basis")).isEqualByComparingTo(basis);
            return true;
        }, positionId());
    }

    private BigDecimal profitAt(Instant date) {
        return jdbc.queryForObject("""
            select t.realized_profit from investment.trades t
            where t.position_id = ? and t.executed_at = ? and t.realized_profit is not null
            """, BigDecimal.class, positionId(), java.sql.Timestamp.from(date));
    }
}
