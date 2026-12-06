package dev.canverse.stocks.investment.action;

import static dev.canverse.stocks.common.TransactionCallbacks.afterCommit;

import dev.canverse.stocks.common.BadRequestException;
import dev.canverse.stocks.common.NotFoundException;
import dev.canverse.stocks.investment.action.CorporateActionRepository.PositionContext;
import dev.canverse.stocks.investment.portfolio.PortfolioRepository;
import dev.canverse.stocks.investment.position.Position;
import dev.canverse.stocks.investment.position.PositionRepository;
import dev.canverse.stocks.investment.trade.InvestmentLedger;
import dev.canverse.stocks.investment.trade.InvestmentLedger.Applied;
import dev.canverse.stocks.investment.trade.PositionReplay;
import dev.canverse.stocks.investment.trade.Trade;
import dev.canverse.stocks.investment.trade.TradeLedgerRepository;
import dev.canverse.stocks.investment.trade.TradeRepository;
import dev.canverse.stocks.market.asset.Asset;
import dev.canverse.stocks.market.asset.AssetRepository;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

@Slf4j
@Service
@RequiredArgsConstructor
public class CorporateActionService {
    private final AssetRepository assetRepository;
    private final PortfolioRepository portfolioRepository;
    private final PositionRepository positionRepository;
    private final TradeRepository tradeRepository;
    private final TradeLedgerRepository tradeLedgers;
    private final CorporateActionRepository repository;

    @Transactional
    public AssetAction recordAction(String marketCode, String symbol, LocalDate tradingDate, Instant effectiveAt, AssetAction.Kind kind,
        Long oldUnits, Long newUnits, String sourceRef) {
        var asset = findAsset(marketCode, symbol);
        var normalizedInstant = validateActionTerms(asset, tradingDate, effectiveAt, kind, oldUnits, newUnits, sourceRef);
        var existing = repository.findActionByAssetAndDate(asset.getId(), tradingDate).orElse(null);
        if (existing != null) {
            if (existing.hasTerms(normalizedInstant, kind, oldUnits, newUnits)) {
                return existing;
            }
            throw new BadRequestException("A corporate action already exists for " + marketCode + ":" + symbol + " on " + tradingDate
                + " with different terms. Revise the existing action to correct its terms.");
        }
        var created = repository.insertAction(asset.getId(), tradingDate, normalizedInstant, kind, oldUnits, newUnits, sourceRef);
        afterCommit(() -> log.atInfo()
            .addKeyValue("event", "corporate_action_recorded")
            .addKeyValue("actionId", created.id())
            .addKeyValue("assetId", created.assetId())
            .addKeyValue("kind", created.kind().name())
            .log("Corporate action recorded"));
        return created;
    }

    @Transactional
    public AssetAction updateAction(long actionId, Instant effectiveAt, AssetAction.Kind kind, Long oldUnits, Long newUnits,
        String sourceRef) {
        var current = lockAction(actionId);
        var asset = assetRepository.findWithMarketById(current.assetId()).orElseThrow(() -> new NotFoundException("Asset not found."));
        var normalizedInstant = validateActionTerms(asset, current.tradingDate(), effectiveAt, kind, oldUnits, newUnits, sourceRef);
        var affected = current.hasTerms(normalizedInstant, kind, oldUnits, newUnits)
            ? List.<CorporateActionRepository.AffectedPosition>of()
            : repository.findAffectedPositions(actionId);
        if (!affected.isEmpty() && kind == AssetAction.Kind.UNSUPPORTED) {
            throw new BadRequestException("Cannot mark an action UNSUPPORTED while confirmed position adjustments reference it.");
        }

        // The repository supplies positions in portfolio ID order. Lock each portfolio once in that order.
        for (var portfolioId : affected.stream().map(CorporateActionRepository.AffectedPosition::portfolioId).distinct().toList()) {
            var portfolio = portfolioRepository.findByIdForUpdate(portfolioId)
                .orElseThrow(() -> new NotFoundException("Portfolio " + portfolioId + " not found."));
            if (portfolio.isArchived()) {
                throw new BadRequestException(
                    "Cannot change action terms with a confirmed adjustment in archived portfolio " + portfolioId + ".");
            }
        }

        var updated = repository.updateAction(actionId, normalizedInstant, kind, oldUnits, newUnits, sourceRef);
        for (var row : affected) {
            var position = positionRepository.findById(row.positionId())
                .orElseThrow(() -> new NotFoundException("Position " + row.positionId() + " not found."));
            var trades = loadValidatedTrades(position);
            var adjustments = repository.findAdjustmentsByPositionId(position.getId());
            var outcome = PositionReplay.applyOrRecompute(position, trades, adjustments, updated);
            repository.updateAdjustmentAnchors(position.getId(), actionId, outcome.before().quantity(), outcome.after().quantity());
        }
        afterCommit(() -> log.atInfo()
            .addKeyValue("event", "corporate_action_updated")
            .addKeyValue("actionId", updated.id())
            .addKeyValue("assetId", updated.assetId())
            .addKeyValue("revalidatedPositions", affected.size())
            .log("Corporate action updated"));
        return updated;
    }

    @Transactional
    public void recordCoverage(String marketCode, String symbol, LocalDate coveredFrom, LocalDate coveredUntil, String sourceRef) {
        var asset = findAsset(marketCode, symbol);
        if (coveredFrom == null || coveredUntil == null || !coveredUntil.isAfter(coveredFrom)) {
            throw new BadRequestException("Coverage requires coveredFrom strictly before exclusive coveredUntil.");
        }
        validateReference(sourceRef);
        repository.upsertCoverage(asset.getId(), coveredFrom, coveredUntil, sourceRef);
    }

    /** Finds positions in the action's asset. Replay determines exposure and eligibility for each position. */
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public List<Long> listCandidatePositionIds(long actionId) {
        return repository.findCandidatePositionIds(requireAction(actionId).assetId());
    }

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public AdjustmentPreview previewAdjustment(long userId, long positionId, long actionId) {
        var row = requireOwnedPosition(userId, positionId);
        var action = requireAction(actionId);
        if (row.assetId() != action.assetId()) {
            throw new BadRequestException("Corporate action asset does not match position asset.");
        }
        return evaluatePreview(positionId, row, action);
    }

    @Transactional
    public void applyAdjustment(long userId, long positionId, long actionId, String confirmationRef) {
        confirm(userId, positionId, actionId, confirmationRef, false);
    }

    @Transactional
    public void recomputeAdjustment(long userId, long positionId, long actionId, String confirmationRef) {
        confirm(userId, positionId, actionId, confirmationRef, true);
    }

    private void confirm(long userId, long positionId, long actionId, String confirmationRef, boolean recompute) {
        validateReference(confirmationRef);
        var context = requireOwnedPosition(userId, positionId);
        var action = lockAction(actionId);
        var position = lockOwnedActivePosition(userId, positionId, context.portfolioId());
        if (position.getAsset().getId() != action.assetId()) {
            throw new BadRequestException("Corporate action asset does not match position asset.");
        }
        if (action.kind() == AssetAction.Kind.UNSUPPORTED) {
            throw new BadRequestException("Unsupported corporate actions cannot be applied as split adjustments.");
        }

        var confirmed = repository.findAdjustmentsByPositionId(positionId);
        var existing = confirmed.stream().filter(item -> item.action().id() == actionId).findFirst().orElse(null);
        long portfolioId = position.getPortfolio().getId();
        if (!recompute && existing != null) {
            var executions = tradeLedgers.findTradesByPositionIds(List.of(positionId)).getOrDefault(positionId, List.of());
            var replay = InvestmentLedger.replay(action.assetId(), executions, confirmed);
            if (!replay.balance().matches(position.getQuantity(), position.getCostBasis())) {
                throw new BadRequestException("Existing adjustment projections require reconciliation.");
            }
            return;
        }
        if (recompute && existing == null) {
            throw new NotFoundException("Confirmed split adjustment not found for this position and action.");
        }

        var outcome = PositionReplay.applyOrRecompute(position, loadValidatedTrades(position), confirmed, action);
        var before = outcome.before();
        var after = outcome.after();
        if (existing == null) {
            repository.insertAdjustment(positionId, actionId, action.assetId(), before.quantity(), after.quantity(), confirmationRef);
        } else {
            repository.updateAdjustment(positionId, actionId, before.quantity(), after.quantity(), confirmationRef);
        }

        afterCommit(() -> log.atInfo()
            .addKeyValue("event", existing == null ? "position_split_applied" : "position_split_recomputed")
            .addKeyValue("portfolioId", portfolioId)
            .addKeyValue("positionId", positionId)
            .addKeyValue("actionId", actionId)
            .log("Position split adjustment confirmed"));
    }

    @Transactional
    public void removeAdjustment(long userId, long positionId, long actionId) {
        var context = requireOwnedPosition(userId, positionId);
        lockAction(actionId);
        var position = lockOwnedActivePosition(userId, positionId, context.portfolioId());
        var trades = loadValidatedTrades(position);
        var confirmed = new ArrayList<>(repository.findAdjustmentsByPositionId(positionId));
        if (!confirmed.removeIf(item -> item.action().id() == actionId)) {
            throw new NotFoundException("Confirmed split adjustment not found for this position and action.");
        }

        PositionReplay.reconstruct(position, trades, confirmed);
        repository.deleteAdjustment(positionId, actionId);

        var portfolioId = position.getPortfolio().getId();
        afterCommit(() -> log.atInfo()
            .addKeyValue("event", "position_split_removed")
            .addKeyValue("portfolioId", portfolioId)
            .addKeyValue("positionId", positionId)
            .addKeyValue("actionId", actionId)
            .log("Position split adjustment removed"));
    }

    private AdjustmentPreview evaluatePreview(long positionId, PositionContext row, AssetAction action) {
        if (row.archived()) {
            return previewWithStatus(action, PreviewStatus.ARCHIVED_PORTFOLIO, "Portfolio is archived.", null);
        }
        if (action.kind() == AssetAction.Kind.UNSUPPORTED) {
            return previewWithStatus(action, PreviewStatus.UNSUPPORTED_ACTION, "Action kind UNSUPPORTED cannot be applied automatically.",
                null);
        }
        var trades = tradeRepository.findAllByPositionId(positionId);
        var confirmed = repository.findAdjustmentsByPositionId(positionId);
        var existing = confirmed.stream().filter(item -> item.action().id() == action.id()).findFirst().orElse(null);
        try {
            PositionReplay.requireRecordedBalance(trades, row.quantity(), row.costBasis());
            var outcome = PositionReplay.preview(row.assetId(), trades, confirmed, action);
            if (existing != null) {
                boolean matches = existing.quantityBefore().compareTo(outcome.before().quantity()) == 0
                    && existing.quantityAfter().compareTo(outcome.after().quantity()) == 0;
                return previewWithStatus(action, matches ? PreviewStatus.ALREADY_APPLIED : PreviewStatus.INCONSISTENT,
                    matches ? "Adjustment is already confirmed." : "Stored adjustment anchors disagree with chronological replay.",
                    outcome);
            }
            return previewWithStatus(action, PreviewStatus.ELIGIBLE, null, outcome);
        } catch (InvestmentLedger.Failure ex) {
            var status = switch (ex.kind()) {
                case ZERO_EXPOSURE -> PreviewStatus.ZERO_EXPOSURE;
                case UNREPRESENTABLE -> PreviewStatus.UNREPRESENTABLE_ENTITLEMENT;
                case AMBIGUOUS -> PreviewStatus.AMBIGUOUS_ORDERING;
                case INCONSISTENT -> PreviewStatus.INCONSISTENT;
            };
            return previewWithStatus(action, status, ex.getMessage(), null);
        } catch (BadRequestException | IllegalArgumentException ex) {
            return previewWithStatus(action, PreviewStatus.INCONSISTENT, ex.getMessage(), null);
        }
    }

    private static AdjustmentPreview previewWithStatus(AssetAction action, PreviewStatus status, String detail, Applied outcome) {
        var before = outcome == null ? null : outcome.before();
        var after = outcome == null ? null : outcome.after();
        return new AdjustmentPreview(action, status, detail, before == null ? null : before.quantity(),
            after == null ? null : after.quantity(), before == null ? null : before.costBasis(), after == null ? null : after.costBasis());
    }

    private PositionContext requireOwnedPosition(long userId, long positionId) {
        return repository.findOwnedPosition(userId, positionId).orElseThrow(() -> new NotFoundException("Position not found."));
    }

    private Position lockOwnedActivePosition(long userId, long positionId, long portfolioId) {
        var portfolio = portfolioRepository.findOwnedForUpdate(portfolioId, userId)
            .orElseThrow(() -> new NotFoundException("Portfolio not found."));
        if (portfolio.isArchived()) {
            throw new BadRequestException("Cannot modify an archived portfolio.");
        }
        return positionRepository.findById(positionId).orElseThrow(() -> new NotFoundException("Position " + positionId + " not found."));
    }

    private List<Trade> loadValidatedTrades(Position position) {
        var trades = tradeRepository.findAllByPositionId(position.getId());
        PositionReplay.requireRecordedBalance(trades, position.getQuantity(), position.getCostBasis());
        return trades;
    }

    private Asset findAsset(String marketCode, String symbol) {
        return assetRepository.findByMarketCodeAndSymbol(marketCode, symbol)
            .orElseThrow(() -> new NotFoundException("Asset " + marketCode + ":" + symbol + " not found."));
    }

    private AssetAction requireAction(long actionId) {
        return repository.findActionById(actionId).orElseThrow(() -> new NotFoundException("Corporate action " + actionId + " not found."));
    }

    // Mutations take the action lock before any portfolio lock. Trade writes take only portfolio locks.
    private AssetAction lockAction(long actionId) {
        return repository.findActionByIdForUpdate(actionId)
            .orElseThrow(() -> new NotFoundException("Corporate action " + actionId + " not found."));
    }

    private static Instant validateActionTerms(Asset asset, LocalDate tradingDate, Instant effectiveAt, AssetAction.Kind kind,
        Long oldUnits, Long newUnits, String sourceRef) {
        if (tradingDate == null || kind == null) {
            throw new BadRequestException("Corporate action requires tradingDate and kind.");
        }
        validateReference(sourceRef);
        if (kind == AssetAction.Kind.UNSUPPORTED) {
            if (oldUnits != null || newUnits != null) {
                throw new BadRequestException("UNSUPPORTED corporate actions must omit oldUnits and newUnits.");
            }
        } else {
            if (oldUnits == null || newUnits == null || oldUnits <= 0 || newUnits <= 0) {
                throw new BadRequestException("Supported split actions require positive oldUnits and newUnits.");
            }
            if (kind == AssetAction.Kind.SPLIT && newUnits <= oldUnits) {
                throw new BadRequestException("SPLIT actions require newUnits > oldUnits.");
            }
            if (kind == AssetAction.Kind.REVERSE_SPLIT && newUnits >= oldUnits) {
                throw new BadRequestException("REVERSE_SPLIT actions require newUnits < oldUnits.");
            }
        }
        if (effectiveAt == null) {
            return null;
        }
        var normalized = effectiveAt.truncatedTo(ChronoUnit.MICROS);
        var localDate = normalized.atZone(ZoneId.of(asset.getMarket().getTimezone())).toLocalDate();
        if (!localDate.equals(tradingDate)) {
            throw new BadRequestException("Effective instant " + normalized + " does not belong to market trading date " + tradingDate
                + " in timezone " + asset.getMarket().getTimezone() + ".");
        }
        return normalized;
    }

    private static void validateReference(String ref) {
        if (ref == null || ref.isBlank() || ref.length() > 500 || ref.chars().anyMatch(ch -> ch < 32)) {
            throw new BadRequestException("A non-empty credential-free reference of at most 500 characters is required.");
        }
    }

    public enum PreviewStatus {
        ELIGIBLE, ALREADY_APPLIED, ZERO_EXPOSURE, ARCHIVED_PORTFOLIO, UNSUPPORTED_ACTION, UNREPRESENTABLE_ENTITLEMENT, AMBIGUOUS_ORDERING, INCONSISTENT
    }

    public record AdjustmentPreview(AssetAction action, PreviewStatus status, String detail, BigDecimal quantityBefore,
        BigDecimal quantityAfter, BigDecimal costBasisBefore, BigDecimal costBasisAfter) {}
}
