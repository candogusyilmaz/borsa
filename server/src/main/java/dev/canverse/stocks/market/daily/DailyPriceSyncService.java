package dev.canverse.stocks.market.daily;

import static dev.canverse.stocks.common.TimingUtils.elapsedMs;

import dev.canverse.stocks.market.daily.DailyPriceCollectorClient.CollectorErrorResponse;
import dev.canverse.stocks.market.daily.DailyPriceCollectorClient.DailyPriceResponse;
import dev.canverse.stocks.market.daily.DailyPriceImportService.ImportResult;
import dev.canverse.stocks.market.daily.DailyPriceRepository.MarketInfo;
import dev.canverse.stocks.market.daily.DailyPriceSyncProperties.MarketSyncConfig;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.locks.ReentrantLock;
import java.util.regex.Pattern;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataAccessException;
import org.springframework.stereotype.Service;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;

@Slf4j
@Service
@RequiredArgsConstructor
public class DailyPriceSyncService {

    private static final String JOB_NAME = "market_daily_price_sync";
    private static final Pattern SHA256_PATTERN = Pattern.compile("^[a-f0-9]{64}$");

    private final DailyPriceCollectorClient collectorClient;
    private final DailyPriceRepository repository;
    private final DailyPriceImportService importService;
    private final DailyPriceSyncProperties properties;
    private final ConcurrentHashMap<String, ReentrantLock> marketLocks = new ConcurrentHashMap<>();

    public List<SessionSyncResult> syncDueSessions(String marketCode) {
        return syncDueSessions(marketCode, Instant.now());
    }

    public List<SessionSyncResult> syncDueSessions(String marketCode, Instant now) {
        long startNanos = System.nanoTime();
        var code = marketCode.toUpperCase(Locale.ROOT);
        var lock = marketLocks.computeIfAbsent(code, ignored -> new ReentrantLock());
        if (!lock.tryLock()) {
            log.atInfo()
                .addKeyValue("event", "market_daily_sync_skipped")
                .addKeyValue("job", JOB_NAME)
                .addKeyValue("market", code)
                .addKeyValue("reason", "already_running")
                .log("Daily market price sync skipped because another run is in progress");
            return List.of();
        }

        try {
            var config = properties.market(code).orElse(null);
            if (config == null) {
                log.atWarn()
                    .addKeyValue("event", "market_daily_sync_skipped")
                    .addKeyValue("job", JOB_NAME)
                    .addKeyValue("market", code)
                    .addKeyValue("reason", "unconfigured_market")
                    .log("Daily market price sync skipped for unconfigured market");
                return List.of();
            }

            var market = repository.findMarket(code).orElse(null);
            if (market == null || !market.active() || market.mic() == null) {
                log.atWarn()
                    .addKeyValue("event", "market_daily_sync_skipped")
                    .addKeyValue("job", JOB_NAME)
                    .addKeyValue("market", code)
                    .addKeyValue("reason", "inactive_or_unknown_market")
                    .log("Daily market price sync skipped for unknown or inactive market");
                return List.of();
            }

            var marketNow = now.atZone(market.zoneId());
            var localToday = marketNow.toLocalDate();
            var latestDateOnlyEligible = marketNow.toLocalTime().isBefore(config.availableAfter()) ? localToday.minusDays(1) : localToday;

            if (!latestDateOnlyEligible.isBefore(config.startDate())
                && repository.findSession(market.id(), latestDateOnlyEligible).isEmpty()) {
                log.atWarn()
                    .addKeyValue("event", "market_daily_calendar_gap")
                    .addKeyValue("job", JOB_NAME)
                    .addKeyValue("market", code)
                    .addKeyValue("tradingDate", latestDateOnlyEligible)
                    .log("No reviewed calendar session found for latest eligible date");
            }

            var dueDates = repository.findMissingOpenSessions(market.id(), config.provider(), market.mic(), config.startDate(), localToday,
                latestDateOnlyEligible, now, config.maxSessionsPerRun());

            if (dueDates.isEmpty()) {
                log.atDebug()
                    .addKeyValue("event", "market_daily_sync_completed")
                    .addKeyValue("job", JOB_NAME)
                    .addKeyValue("market", code)
                    .addKeyValue("dueCount", 0)
                    .addKeyValue("durationMs", elapsedMs(startNanos))
                    .log("No missing daily market sessions due");
                return List.of();
            }

            var results = new ArrayList<SessionSyncResult>(dueDates.size());
            for (var date : dueDates) {
                var result = syncConfiguredSession(market, config, date, now);
                results.add(result);
                if (result.stopRun()) {
                    break;
                }
            }

            long acceptedCount = results.stream().filter(r -> r.outcome() == Outcome.ACCEPTED).count();
            long unchangedCount = results.stream().filter(r -> r.outcome() == Outcome.UNCHANGED).count();
            long failedCount = results.stream().filter(SessionSyncResult::isFailure).count();
            var logEvent = failedCount == 0 ? log.atInfo() : log.atWarn();
            logEvent.addKeyValue("event", "market_daily_sync_completed")
                .addKeyValue("job", JOB_NAME)
                .addKeyValue("market", code)
                .addKeyValue("provider", config.provider())
                .addKeyValue("dueCount", dueDates.size())
                .addKeyValue("attemptedCount", results.size())
                .addKeyValue("acceptedCount", acceptedCount)
                .addKeyValue("unchangedCount", unchangedCount)
                .addKeyValue("failedCount", failedCount)
                .addKeyValue("durationMs", elapsedMs(startNanos))
                .log("Daily market price sync run completed");

            return List.copyOf(results);
        } finally {
            lock.unlock();
        }
    }

    public SessionSyncResult syncSession(String marketCode, LocalDate tradingDate) {
        return syncSession(marketCode, tradingDate, Instant.now());
    }

    public SessionSyncResult syncSession(String marketCode, LocalDate tradingDate, Instant now) {
        var code = marketCode.toUpperCase(Locale.ROOT);
        var config = properties.market(code).orElse(null);
        if (config == null) {
            return SessionSyncResult.skipped(tradingDate, Outcome.SKIPPED, "unconfigured_market");
        }
        var market = repository.findMarket(code).orElse(null);
        if (market == null || !market.active() || market.mic() == null) {
            return SessionSyncResult.skipped(tradingDate, Outcome.SKIPPED, "inactive_or_unknown_market");
        }
        return syncConfiguredSession(market, config, tradingDate, now);
    }

    private SessionSyncResult syncConfiguredSession(MarketInfo market, MarketSyncConfig config, LocalDate tradingDate, Instant now) {
        long startNanos = System.nanoTime();
        var session = repository.findSession(market.id(), tradingDate).orElse(null);
        if (session == null) {
            return SessionSyncResult.skipped(tradingDate, Outcome.SKIPPED, "calendar_missing");
        }
        if (!session.open()) {
            return SessionSyncResult.skipped(tradingDate, Outcome.SKIPPED, "market_closed");
        }
        if (!session.isEligibleAt(now, market.zoneId(), config.availableAfter())) {
            return SessionSyncResult.skipped(tradingDate, Outcome.SKIPPED, "session_pending");
        }

        DailyPriceResponse response;
        try {
            response = collectorClient.fetchDailyPrices(config.resolvedCollectorPath(market.code()), tradingDate);
        } catch (RestClientResponseException ex) {
            int status = ex.getStatusCode().value();
            var errorCode = extractErrorCode(ex);
            var reason = errorCode != null ? errorCode : "http_" + status;
            return acquisitionFailed(market, config, tradingDate, status, reason, status == 429 || status == 503, startNanos);
        } catch (ResourceAccessException ex) {
            return acquisitionFailed(market, config, tradingDate, null, "collector_unreachable", true, startNanos);
        } catch (RestClientException ex) {
            return acquisitionFailed(market, config, tradingDate, null, "invalid_collector_payload", false, startNanos);
        }

        var contractError = validateResponse(response, market, config, tradingDate);
        if (contractError != null) {
            log.atWarn()
                .addKeyValue("event", "market_daily_sync_rejected")
                .addKeyValue("job", JOB_NAME)
                .addKeyValue("market", market.code())
                .addKeyValue("provider", config.provider())
                .addKeyValue("tradingDate", tradingDate)
                .addKeyValue("reason", contractError)
                .addKeyValue("durationMs", elapsedMs(startNanos))
                .log("Collector response failed boundary validation");
            return SessionSyncResult.failed(tradingDate, Outcome.REJECTED, contractError, false);
        }

        ImportResult importResult;
        try {
            importResult = importService.importSession(market, config, response, now);
        } catch (DataAccessException ex) {
            log.atError()
                .addKeyValue("event", "market_daily_sync_persistence_failed")
                .addKeyValue("job", JOB_NAME)
                .addKeyValue("market", market.code())
                .addKeyValue("provider", config.provider())
                .addKeyValue("tradingDate", tradingDate)
                .addKeyValue("errorType", ex.getClass().getSimpleName())
                .addKeyValue("durationMs", elapsedMs(startNanos))
                .setCause(ex)
                .log("Daily market price import rolled back");
            return SessionSyncResult.failed(tradingDate, Outcome.PERSISTENCE_FAILED, "persistence_failed", false);
        }

        return toSessionResult(market, config, tradingDate, importResult, startNanos);
    }

    private SessionSyncResult toSessionResult(MarketInfo market, MarketSyncConfig config, LocalDate tradingDate, ImportResult result,
        long startNanos) {
        return switch (result.status()) {
            case ACCEPTED -> {
                log.atInfo()
                    .addKeyValue("event", "market_daily_sync_session_completed")
                    .addKeyValue("job", JOB_NAME)
                    .addKeyValue("market", market.code())
                    .addKeyValue("provider", config.provider())
                    .addKeyValue("tradingDate", tradingDate)
                    .addKeyValue("outcome", "accepted")
                    .addKeyValue("batchId", result.batchId())
                    .addKeyValue("pricedCount", result.pricedCount())
                    .addKeyValue("suspendedCount", result.suspendedCount())
                    .addKeyValue("noTradeCount", result.noTradeCount())
                    .addKeyValue("durationMs", elapsedMs(startNanos))
                    .log("Accepted daily market prices");
                yield new SessionSyncResult(tradingDate, Outcome.ACCEPTED, null, result.batchId(), result.pricedCount(),
                    result.suspendedCount(), result.noTradeCount(), false);
            }
            case UNCHANGED -> {
                log.atInfo()
                    .addKeyValue("event", "market_daily_sync_session_completed")
                    .addKeyValue("job", JOB_NAME)
                    .addKeyValue("market", market.code())
                    .addKeyValue("provider", config.provider())
                    .addKeyValue("tradingDate", tradingDate)
                    .addKeyValue("outcome", "unchanged")
                    .addKeyValue("pricedCount", result.pricedCount())
                    .addKeyValue("suspendedCount", result.suspendedCount())
                    .addKeyValue("noTradeCount", result.noTradeCount())
                    .addKeyValue("durationMs", elapsedMs(startNanos))
                    .log("Daily market prices already recorded and unchanged");
                yield new SessionSyncResult(tradingDate, Outcome.UNCHANGED, null, null, result.pricedCount(), result.suspendedCount(),
                    result.noTradeCount(), false);
            }
            case CONFLICT -> {
                log.atWarn()
                    .addKeyValue("event", "market_daily_sync_conflict")
                    .addKeyValue("job", JOB_NAME)
                    .addKeyValue("market", market.code())
                    .addKeyValue("provider", config.provider())
                    .addKeyValue("tradingDate", tradingDate)
                    .addKeyValue("conflictCount", result.issueCount())
                    .addKeyValue("sampleConflicts", String.join(",", result.sampleIssues()))
                    .addKeyValue("durationMs", elapsedMs(startNanos))
                    .log("Rejected conflicting daily market prices without overwriting stored history");
                yield SessionSyncResult.failed(tradingDate, Outcome.CONFLICT, result.reason(), false);
            }
            case REJECTED -> {
                log.atWarn()
                    .addKeyValue("event", "market_daily_sync_rejected")
                    .addKeyValue("job", JOB_NAME)
                    .addKeyValue("market", market.code())
                    .addKeyValue("provider", config.provider())
                    .addKeyValue("tradingDate", tradingDate)
                    .addKeyValue("reason", result.reason())
                    .addKeyValue("issueCount", result.issueCount())
                    .addKeyValue("sampleIssues", String.join(",", result.sampleIssues()))
                    .addKeyValue("durationMs", elapsedMs(startNanos))
                    .log("Rejected incomplete or invalid daily market observations");
                yield SessionSyncResult.failed(tradingDate, Outcome.REJECTED, result.reason(), false);
            }
        };
    }

    String validateResponse(DailyPriceResponse response, MarketInfo market, MarketSyncConfig config, LocalDate expectedDate) {
        if (response == null) {
            return "empty_response";
        }
        if (!expectedDate.equals(response.tradingDate())) {
            return "trading_date_mismatch";
        }
        if (!config.provider().equals(response.source())) {
            return "source_mismatch";
        }
        if (!market.mic().equals(response.venue())) {
            return "venue_mismatch";
        }
        if (response.sourceUrl() == null || response.sourceUrl().isBlank()) {
            return "missing_source_url";
        }
        if (response.sha256() == null || !SHA256_PATTERN.matcher(response.sha256()).matches()) {
            return "invalid_sha256";
        }
        if (response.observations() == null || response.observations().isEmpty()) {
            return "empty_observations";
        }
        if ("HTTP".equals(response.mode())) {
            if (response.retrievedAt() == null) {
                return "missing_retrieved_at";
            }
        } else if ("RETAINED_FIXTURE".equals(response.mode())) {
            if (!properties.allowFixtures()) {
                return "fixture_mode_disallowed";
            }
        } else {
            return "unsupported_mode";
        }
        return null;
    }

    private SessionSyncResult acquisitionFailed(MarketInfo market, MarketSyncConfig config, LocalDate tradingDate, Integer httpStatus,
        String errorCode, boolean stopRun, long startNanos) {
        log.atWarn()
            .addKeyValue("event", "market_daily_sync_acquisition_failed")
            .addKeyValue("job", JOB_NAME)
            .addKeyValue("market", market.code())
            .addKeyValue("provider", config.provider())
            .addKeyValue("tradingDate", tradingDate)
            .addKeyValue("httpStatus", httpStatus)
            .addKeyValue("errorCode", errorCode)
            .addKeyValue("stopRun", stopRun)
            .addKeyValue("durationMs", elapsedMs(startNanos))
            .log("Daily market price acquisition failed");
        return SessionSyncResult.failed(tradingDate, Outcome.ACQUISITION_FAILED, errorCode, stopRun);
    }

    private static String extractErrorCode(RestClientResponseException ex) {
        try {
            var body = ex.getResponseBodyAs(CollectorErrorResponse.class);
            if (body != null && body.detail() != null && body.detail().code() != null && !body.detail().code().isBlank()) {
                return body.detail().code();
            }
        } catch (Exception ignored) {
            // Fall back to HTTP status classification without logging raw upstream payloads.
        }
        return null;
    }

    public enum Outcome {
        ACCEPTED, UNCHANGED, SKIPPED, CONFLICT, REJECTED, ACQUISITION_FAILED, PERSISTENCE_FAILED
    }

    public record SessionSyncResult(LocalDate tradingDate, Outcome outcome, String reason, Long batchId, int pricedCount,
        int suspendedCount, int noTradeCount, boolean stopRun) {
        static SessionSyncResult skipped(LocalDate tradingDate, Outcome outcome, String reason) {
            return new SessionSyncResult(tradingDate, outcome, reason, null, 0, 0, 0, false);
        }

        static SessionSyncResult failed(LocalDate tradingDate, Outcome outcome, String reason, boolean stopRun) {
            return new SessionSyncResult(tradingDate, outcome, reason, null, 0, 0, 0, stopRun);
        }

        boolean isFailure() {
            return outcome == Outcome.CONFLICT || outcome == Outcome.REJECTED || outcome == Outcome.ACQUISITION_FAILED
                || outcome == Outcome.PERSISTENCE_FAILED;
        }
    }
}
