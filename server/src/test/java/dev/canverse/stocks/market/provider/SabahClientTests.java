package dev.canverse.stocks.market.provider;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import org.junit.jupiter.api.Test;

class SabahClientTests {
    @Test
    void usesFeedDateAndKeepsMissingChangeUnknown() {
        var result = SabahClient.parseStockData("""
            callbackRT({ "data" : "2026 | 11 | 27 | 18 | 9 | 53 | ~A1CAP|2,64|10|18:05|0.24|000|~AQ|3,12||18:01||0|"});
            """);
        assertThat(result.data()).hasSize(2);
        assertThat(result.data().getFirst().time()).isEqualTo(Instant.parse("2026-11-27T15:05:00Z"));
        assertThat(result.data().get(1).change()).isNull();
        assertThat(SabahClient.parseStockData("~AQ|3,12||18:01||0|").data()).isEmpty();
    }
}
