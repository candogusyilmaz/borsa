package dev.canverse.stocks.investment.action;

import java.math.BigDecimal;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
@RequiredArgsConstructor
public class CorporateActionRepository {
    private static final String SELECT_ACTIONS = """
        SELECT act.id, act.asset_id, m.timezone,
               act.trading_date, act.effective_at, act.kind, act.old_units, act.new_units, act.source_ref
        FROM market.asset_actions act
        JOIN market.assets a ON a.id = act.asset_id
        JOIN market.markets m ON m.id = a.market_id
        """;

    private static final String SELECT_ADJUSTMENTS = """
        SELECT s.position_id, s.quantity_before, s.quantity_after, s.confirmed_at, s.confirmation_ref,
               act.id, act.asset_id, m.timezone,
               act.trading_date, act.effective_at, act.kind, act.old_units, act.new_units, act.source_ref
        FROM investment.position_split_adjustments s
        JOIN market.asset_actions act ON act.id = s.action_id
        JOIN market.assets a ON a.id = act.asset_id
        JOIN market.markets m ON m.id = a.market_id
        """;

    private final JdbcClient jdbc;

    public Optional<AssetAction> findActionById(long actionId) {
        return jdbc.sql(SELECT_ACTIONS + " WHERE act.id = :actionId")
            .param("actionId", actionId)
            .query(CorporateActionRepository::mapAction)
            .optional();
    }

    public Optional<AssetAction> findActionByIdForUpdate(long actionId) {
        return jdbc.sql(SELECT_ACTIONS + " WHERE act.id = :actionId FOR NO KEY UPDATE OF act")
            .param("actionId", actionId)
            .query(CorporateActionRepository::mapAction)
            .optional();
    }

    public Optional<AssetAction> findActionByAssetAndDate(long assetId, LocalDate tradingDate) {
        return jdbc.sql(SELECT_ACTIONS + " WHERE act.asset_id = :assetId AND act.trading_date = :tradingDate")
            .param("assetId", assetId)
            .param("tradingDate", tradingDate)
            .query(CorporateActionRepository::mapAction)
            .optional();
    }

    public List<AssetAction> findActionsByAssetIds(Collection<Long> assetIds) {
        if (assetIds.isEmpty()) {
            return List.of();
        }
        return jdbc.sql(SELECT_ACTIONS + " WHERE act.asset_id IN (:assetIds) ORDER BY act.asset_id, act.trading_date, act.id")
            .param("assetIds", assetIds)
            .query(CorporateActionRepository::mapAction)
            .list();
    }

    public AssetAction insertAction(long assetId, LocalDate tradingDate, Instant effectiveAt, AssetAction.Kind kind, Long oldUnits,
        Long newUnits, String sourceRef) {
        long id = jdbc.sql("""
            INSERT INTO market.asset_actions (asset_id, trading_date, effective_at, kind, old_units, new_units, source_ref)
            VALUES (:assetId, :tradingDate, :effectiveAt, :kind, :oldUnits, :newUnits, :sourceRef)
            RETURNING id
            """)
            .param("assetId", assetId)
            .param("tradingDate", tradingDate)
            .param("effectiveAt", effectiveAt == null ? null : effectiveAt.atOffset(ZoneOffset.UTC))
            .param("kind", kind.name())
            .param("oldUnits", oldUnits)
            .param("newUnits", newUnits)
            .param("sourceRef", sourceRef)
            .query(Long.class)
            .single();
        return findActionById(id).orElseThrow();
    }

    public AssetAction updateAction(long actionId, Instant effectiveAt, AssetAction.Kind kind, Long oldUnits, Long newUnits,
        String sourceRef) {
        jdbc.sql("""
            UPDATE market.asset_actions
            SET effective_at = :effectiveAt, kind = :kind, old_units = :oldUnits, new_units = :newUnits, source_ref = :sourceRef
            WHERE id = :actionId
            """)
            .param("actionId", actionId)
            .param("effectiveAt", effectiveAt == null ? null : effectiveAt.atOffset(ZoneOffset.UTC))
            .param("kind", kind.name())
            .param("oldUnits", oldUnits)
            .param("newUnits", newUnits)
            .param("sourceRef", sourceRef)
            .update();
        return findActionById(actionId).orElseThrow();
    }

    public void upsertCoverage(long assetId, LocalDate coveredFrom, LocalDate coveredUntil, String sourceRef) {
        jdbc.sql(
            """
                INSERT INTO market.asset_action_coverage (asset_id, covered_from, covered_until, source_ref, reviewed_at)
                VALUES (:assetId, :coveredFrom, :coveredUntil, :sourceRef, now())
                ON CONFLICT (asset_id) DO UPDATE
                SET covered_from = EXCLUDED.covered_from,
                    covered_until = EXCLUDED.covered_until,
                    source_ref = EXCLUDED.source_ref,
                    reviewed_at = now()
                WHERE (market.asset_action_coverage.covered_from, market.asset_action_coverage.covered_until,
                       market.asset_action_coverage.source_ref) IS DISTINCT FROM (EXCLUDED.covered_from, EXCLUDED.covered_until, EXCLUDED.source_ref)
                """)
            .param("assetId", assetId)
            .param("coveredFrom", coveredFrom)
            .param("coveredUntil", coveredUntil)
            .param("sourceRef", sourceRef)
            .update();
    }

    public List<PositionSplitAdjustment> findAdjustmentsByPositionId(long positionId) {
        return findAdjustmentsByPositionIds(List.of(positionId));
    }

    public List<PositionSplitAdjustment> findAdjustmentsByPositionIds(Collection<Long> positionIds) {
        if (positionIds.isEmpty()) {
            return List.of();
        }
        return jdbc.sql(SELECT_ADJUSTMENTS + " WHERE s.position_id IN (:positionIds)")
            .param("positionIds", positionIds)
            .query(CorporateActionRepository::mapAdjustment)
            .list();
    }

    public List<AffectedPosition> findAffectedPositions(long actionId) {
        return jdbc.sql("""
            SELECT p.id, p.portfolio_id
            FROM investment.position_split_adjustments s
            JOIN investment.positions p ON p.id = s.position_id
            WHERE s.action_id = :actionId
            ORDER BY p.portfolio_id, p.id
            """).param("actionId", actionId).query((rs, row) -> new AffectedPosition(rs.getLong("id"), rs.getLong("portfolio_id"))).list();
    }

    public record AffectedPosition(long positionId, long portfolioId) {}

    public void insertAdjustment(long positionId, long actionId, long assetId, BigDecimal quantityBefore, BigDecimal quantityAfter,
        String confirmationRef) {
        jdbc.sql("""
            INSERT INTO investment.position_split_adjustments
                (position_id, action_id, asset_id, quantity_before, quantity_after, confirmed_at, confirmation_ref)
            VALUES (:positionId, :actionId, :assetId, :quantityBefore, :quantityAfter, now(), :confirmationRef)
            """)
            .param("positionId", positionId)
            .param("actionId", actionId)
            .param("assetId", assetId)
            .param("quantityBefore", quantityBefore)
            .param("quantityAfter", quantityAfter)
            .param("confirmationRef", confirmationRef)
            .update();
    }

    public void updateAdjustment(long positionId, long actionId, BigDecimal quantityBefore, BigDecimal quantityAfter,
        String confirmationRef) {
        jdbc.sql("""
            UPDATE investment.position_split_adjustments
            SET quantity_before = :quantityBefore,
                quantity_after = :quantityAfter,
                confirmed_at = now(),
                confirmation_ref = :confirmationRef
            WHERE position_id = :positionId AND action_id = :actionId
            """)
            .param("positionId", positionId)
            .param("actionId", actionId)
            .param("quantityBefore", quantityBefore)
            .param("quantityAfter", quantityAfter)
            .param("confirmationRef", confirmationRef)
            .update();
    }

    void updateAdjustmentAnchors(long positionId, long actionId, BigDecimal quantityBefore, BigDecimal quantityAfter) {
        jdbc.sql("""
            UPDATE investment.position_split_adjustments
            SET quantity_before = :quantityBefore, quantity_after = :quantityAfter
            WHERE position_id = :positionId AND action_id = :actionId
            """)
            .param("positionId", positionId)
            .param("actionId", actionId)
            .param("quantityBefore", quantityBefore)
            .param("quantityAfter", quantityAfter)
            .update();
    }

    public void deleteAdjustment(long positionId, long actionId) {
        jdbc.sql("DELETE FROM investment.position_split_adjustments WHERE position_id = :positionId AND action_id = :actionId")
            .param("positionId", positionId)
            .param("actionId", actionId)
            .update();
    }

    List<Long> findCandidatePositionIds(long assetId) {
        return jdbc.sql("SELECT id FROM investment.positions WHERE asset_id = :assetId ORDER BY id")
            .param("assetId", assetId)
            .query(Long.class)
            .list();
    }

    Optional<PositionContext> findOwnedPosition(long userId, long positionId) {
        return jdbc.sql("""
            SELECT pos.portfolio_id, p.archived, pos.asset_id, pos.quantity, pos.cost_basis
            FROM investment.positions pos
            JOIN investment.portfolios p ON p.id = pos.portfolio_id
            WHERE pos.id = :positionId AND p.user_id = :userId
            """)
            .param("positionId", positionId)
            .param("userId", userId)
            .query((row, index) -> new PositionContext(row.getLong("portfolio_id"), row.getBoolean("archived"), row.getLong("asset_id"),
                row.getBigDecimal("quantity"), row.getBigDecimal("cost_basis")))
            .optional();
    }

    private static AssetAction mapAction(ResultSet rs, int index) throws SQLException {
        var effectiveAt = rs.getObject("effective_at", OffsetDateTime.class);
        var oldUnits = rs.getObject("old_units", Long.class);
        var newUnits = rs.getObject("new_units", Long.class);
        return new AssetAction(rs.getLong("id"), rs.getLong("asset_id"), rs.getString("timezone"),
            rs.getObject("trading_date", LocalDate.class), effectiveAt == null ? null : effectiveAt.toInstant(),
            AssetAction.Kind.valueOf(rs.getString("kind")), oldUnits, newUnits, rs.getString("source_ref"));
    }

    private static PositionSplitAdjustment mapAdjustment(ResultSet rs, int index) throws SQLException {
        return new PositionSplitAdjustment(rs.getLong("position_id"), mapAction(rs, index), rs.getBigDecimal("quantity_before"),
            rs.getBigDecimal("quantity_after"), rs.getObject("confirmed_at", OffsetDateTime.class).toInstant(),
            rs.getString("confirmation_ref"));
    }

    record PositionContext(long portfolioId, boolean archived, long assetId, BigDecimal quantity, BigDecimal costBasis) {}
}
