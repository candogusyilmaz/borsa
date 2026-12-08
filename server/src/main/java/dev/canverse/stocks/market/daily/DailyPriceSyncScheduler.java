package dev.canverse.stocks.market.daily;

import jakarta.annotation.PostConstruct;
import java.util.Locale;
import java.util.TimeZone;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.TaskScheduler;
import org.springframework.scheduling.support.CronTrigger;
import org.springframework.stereotype.Component;

@Slf4j
@Component
@RequiredArgsConstructor
class DailyPriceSyncScheduler {

    private static final String JOB_NAME = "market_daily_price_sync";

    private final TaskScheduler taskScheduler;
    private final DailyPriceSyncProperties properties;
    private final DailyPriceRepository repository;
    private final DailyPriceSyncService syncService;

    @PostConstruct
    void scheduleAll() {
        if (!properties.enabled()) {
            log.atInfo().addKeyValue("job", JOB_NAME).addKeyValue("enabled", false).log("Daily market price sync disabled");
            return;
        }

        properties.markets().forEach((marketKey, config) -> {
            var marketCode = marketKey.toUpperCase(Locale.ROOT);
            if (!config.enabled()) {
                log.atInfo()
                    .addKeyValue("job", JOB_NAME)
                    .addKeyValue("market", marketCode)
                    .addKeyValue("enabled", false)
                    .log("Daily market price sync disabled for market");
                return;
            }
            if (config.cron() == null || config.cron().isBlank() || "-".equals(config.cron().trim())) {
                log.atInfo()
                    .addKeyValue("job", JOB_NAME)
                    .addKeyValue("market", marketCode)
                    .log("Daily market price sync cron disabled for market");
                return;
            }
            var market = repository.findMarket(marketCode).orElse(null);
            if (market == null || !market.active() || market.mic() == null) {
                log.atWarn()
                    .addKeyValue("job", JOB_NAME)
                    .addKeyValue("market", marketCode)
                    .log("Skipping daily price sync schedule for unknown or inactive market");
                return;
            }

            var trigger = new CronTrigger(config.cron(), TimeZone.getTimeZone(market.zoneId()));
            taskScheduler.schedule(() -> syncService.syncDueSessions(marketCode), trigger);
            log.atInfo()
                .addKeyValue("job", JOB_NAME)
                .addKeyValue("market", marketCode)
                .addKeyValue("provider", config.provider())
                .addKeyValue("cron", config.cron())
                .addKeyValue("timezone", market.timezone())
                .log("Scheduled daily market price sync");
        });
    }
}
