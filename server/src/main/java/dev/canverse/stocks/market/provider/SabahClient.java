package dev.canverse.stocks.market.provider;

import static dev.canverse.stocks.common.TimingUtils.elapsedMs;

import java.math.BigDecimal;
import java.time.DateTimeException;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestTemplate;

@Slf4j
@Service
public class SabahClient {
    private static final String PROVIDER_NAME = "Sabah";

    private final RestTemplate client;

    public SabahClient() {
        this.client = new RestTemplate();
    }

    public CanliBorsaVerileri fetchBistStocks() {
        long startNanos = System.nanoTime();
        log.atDebug()
            .addKeyValue("provider", PROVIDER_NAME)
            .addKeyValue("market", "BIST")
            .log("Fetching BIST quotes from external provider");

        String result;
        try {
            result = client.getForObject("https://www.sabah.com.tr/json/canli-borsa-verileri", String.class);
        } catch (RestClientException e) {
            log.atWarn()
                .addKeyValue("event", "external_provider_failed")
                .addKeyValue("provider", PROVIDER_NAME)
                .addKeyValue("market", "BIST")
                .addKeyValue("exception", e.getClass().getSimpleName())
                .addKeyValue("durationMs", elapsedMs(startNanos))
                .log("Failed to fetch BIST quotes from provider");
            return new CanliBorsaVerileri(List.of());
        }

        if (result == null) {
            log.atWarn()
                .addKeyValue("event", "external_provider_failed")
                .addKeyValue("provider", PROVIDER_NAME)
                .addKeyValue("market", "BIST")
                .addKeyValue("reason", "empty_response")
                .addKeyValue("durationMs", elapsedMs(startNanos))
                .log("External provider returned empty BIST response");
            return new CanliBorsaVerileri(List.of());
        }

        return parseStockData(result);
    }

    static CanliBorsaVerileri parseStockData(String data) {
        var stockDataList = new ArrayList<CanliBorsaVerileri.Item>();

        String cleanedData = data.replace("callbackRT({ \"data\" : \"", "").replace("\"});", "");
        var entries = cleanedData.split("~");
        var header = entries[0].strip().split("\\s*\\|\\s*");
        if (header.length < 6) {
            return new CanliBorsaVerileri(List.of());
        }
        LocalDate publishedDate;
        LocalTime publishedTime;
        try {
            publishedDate = LocalDate.of(Integer.parseInt(header[0]), Integer.parseInt(header[1]), Integer.parseInt(header[2]));
            publishedTime = LocalTime.of(Integer.parseInt(header[3]), Integer.parseInt(header[4]), Integer.parseInt(header[5]));
        } catch (DateTimeException | NumberFormatException invalidHeader) {
            return new CanliBorsaVerileri(List.of());
        }
        var istanbul = ZoneId.of("Europe/Istanbul");
        for (int i = 1; i < entries.length; i++) {
            var fields = entries[i].split("\\|", -1);
            if (fields.length < 6) {
                continue;
            }
            try {
                var time = LocalTime.parse(fields[3].trim());
                if (!time.isAfter(publishedTime)) {
                    var observedAt = time.atDate(publishedDate).atZone(istanbul).toInstant();
                    var price = new BigDecimal(fields[1].trim().replace(',', '.'));
                    var change = fields[4].isBlank() ? null : new BigDecimal(fields[4].trim().replace(',', '.'));
                    stockDataList.add(new CanliBorsaVerileri.Item(fields[0], price, change, observedAt));
                }
            } catch (DateTimeException | NumberFormatException invalidRow) {
                // Ignore malformed rows without discarding the rest of the feed.
            }
        }

        return new CanliBorsaVerileri(stockDataList);
    }
}
