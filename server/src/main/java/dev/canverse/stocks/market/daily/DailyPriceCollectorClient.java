package dev.canverse.stocks.market.daily;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.service.annotation.GetExchange;
import org.springframework.web.service.annotation.HttpExchange;

@HttpExchange
public interface DailyPriceCollectorClient {

    @GetExchange("/{market}/daily-prices")
    DailyPriceResponse fetchDailyPrices(@PathVariable("market") String market,
        @RequestParam("date") @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date);

    @JsonIgnoreProperties(ignoreUnknown = true)
    record DailyPriceResponse(String source, String venue, String mode, @JsonProperty("source_url") String sourceUrl, String sha256,
        @JsonProperty("retrieved_at") OffsetDateTime retrievedAt, @JsonProperty("trading_date") LocalDate tradingDate,
        List<Observation> observations) {}

    @JsonIgnoreProperties(ignoreUnknown = true)
    record Observation(@JsonProperty("source_code") String sourceCode, ObservationStatus status,
        @JsonProperty("raw_close") BigDecimal rawClose) {}

    enum ObservationStatus {
        OFFICIAL_CLOSE, SUSPENDED, NO_TRADE, MISSING_CLOSE
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    record CollectorErrorResponse(Detail detail) {
        @JsonIgnoreProperties(ignoreUnknown = true)
        record Detail(String code, String message, @JsonProperty("trading_date") LocalDate tradingDate,
            @JsonProperty("upstream_status") Integer upstreamStatus) {}
    }
}
