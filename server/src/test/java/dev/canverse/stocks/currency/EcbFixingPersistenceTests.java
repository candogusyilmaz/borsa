package dev.canverse.stocks.currency;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;

@SpringBootTest
@Transactional
class EcbFixingPersistenceTests {
    @Autowired
    private EcbFxRepository repository;

    @Test
    void importsNewSlicesAndNeverMergesAConflictingFixing() {
        var friday = LocalDate.of(2090, 4, 7);
        var monday = friday.plusDays(3);
        var initial = Map.of("USD", new BigDecimal("1.25"), "TRY", new BigDecimal("50.25"));
        var usdOnly = Map.of("USD", new BigDecimal("1.3"));
        var result = store(Map.of(friday, initial), friday);
        assertThat(result.accepted()).isEqualTo(1);
        assertThat(repository.ratesAt(friday)).isEqualTo(initial);

        result = store(Map.of(friday, usdOnly, monday, usdOnly), monday);
        assertThat(result.accepted()).isEqualTo(1);
        assertThat(result.conflicts()).isEqualTo(1);
        assertThat(result.unavailableCurrencies().split(",")).contains("TRY", "RUB");
        assertThat(repository.ratesAt(friday)).isEqualTo(initial);
        assertThat(repository.ratesAt(monday)).isEqualTo(usdOnly);
        assertThat(repository.ratesAt(friday.plusDays(1))).isEmpty();

        result = store(Map.of(friday, initial, monday, usdOnly), monday);
        assertThat(result.unchanged()).isEqualTo(2);
        assertThat(result.accepted()).isZero();
    }

    private EcbFxRepository.Result store(Map<LocalDate, Map<String, BigDecimal>> values, LocalDate expected) {
        return repository.insertRecent(values, expected, "synthetic-fixture", "0".repeat(64), OffsetDateTime.now());
    }
}
