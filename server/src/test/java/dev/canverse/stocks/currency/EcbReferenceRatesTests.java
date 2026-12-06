package dev.canverse.stocks.currency;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class EcbReferenceRatesTests {
    private static final LocalDate FIXING = LocalDate.of(2026, 4, 2);
    private static final Instant AS_OF = Instant.parse("2026-04-07T08:00:00Z");
    private static final Map<String, BigDecimal> ECB = Map.of("USD", bd("1.25"), "TRY", bd("50"), "GBP", bd("0.8"), "JPY", bd("150"), "CNY",
        bd("7.5"));

    @ParameterizedTest
    @CsvSource({"TRY, USD, 1000, 25", "USD, TRY, 1000, 40000", "GBP, EUR, 1000, 1250", "USD, JPY, 1000, 120000", "CNY, USD, 120, 20"})
    void convertsUsingTheLegsAndDateOfOneEcbFixing(String from, String to, String amount, String converted) {
        var ecb = new CurrentFx.Fixing(FIXING, ECB).between(from, to);
        assertThat(ecb.convert(bd(amount))).isEqualByComparingTo(converted);
        assertThat(ecb.fixingDate()).isEqualTo(FIXING);
    }

    @ParameterizedTest
    @CsvSource({"2026-04-03T16:00:00Z,2026-04-02", "2026-04-04T16:00:00Z,2026-04-02", "2026-04-06T16:00:00Z,2026-04-02",
        "2026-04-07T14:59:00Z,2026-04-02", "2026-04-07T15:00:00Z,2026-04-07", "2026-12-28T12:00:00Z,2026-12-24",
        "2026-12-28T16:00:00Z,2026-12-28", "2026-11-29T14:00:00Z,2026-11-27"})
    void expectsTheLatestPublicationAfterItsGracePeriod(String asOf, String fixing) {
        assertThat(EcbPublicationCalendar.latestExpected(Instant.parse(asOf))).isEqualTo(LocalDate.parse(fixing));
    }

    @ParameterizedTest
    @CsvSource({"1999-01-03T17:00:00Z,", "1999-04-02T17:00:00Z,1999-04-02", "1999-04-05T17:00:00Z,1999-04-05",
        "1999-12-31T17:00:00Z,1999-12-30", "2000-04-24T17:00:00Z,2000-04-20", "2001-12-31T17:00:00Z,2001-12-28",
        "2002-12-31T17:00:00Z,2002-12-31"})
    void selectsThePublishedScheduleForEarlyEcbDates(String cutoff, LocalDate expected) {
        assertThat(EcbPublicationCalendar.latestExpected(Instant.parse(cutoff))).isEqualTo(expected);
    }

    @Test
    void historicalFixingsDoNotCarryAcrossAnExpected1999Publication() {
        var friday = LocalDate.parse("1999-04-02");
        var monday = LocalDate.parse("1999-04-05");
        var ecb = mock(EcbFxRepository.class);
        var fx = new CurrentFx(ecb);
        var previous = Map.of("USD", bd("1.0772"));
        when(ecb.ratesBetween(friday, monday)).thenReturn(Map.of(friday, previous));
        var missing = fx.historical(friday, monday);
        assertThat(missing.get(friday.plusDays(1)).between("EUR", "USD").convert(bd("100"))).isEqualByComparingTo("107.72");
        assertThat(missing.get(monday).between("EUR", "USD")).isNull();
        assertThat(missing.get(monday).between("USD", "USD").convert(bd("100"))).isEqualTo(bd("100"));

        when(ecb.ratesBetween(friday, monday)).thenReturn(Map.of(friday, previous, monday, Map.of("USD", bd("1.0752"))));
        var published = fx.historical(friday, monday).get(monday).between("EUR", "USD");
        assertThat(published.fixingDate()).isEqualTo(monday);
        assertThat(published.convert(bd("100"))).isEqualByComparingTo("107.52");
    }

    @Test
    void missingExpectedFixingOrMissingLegNeverUseAnOlderObservation() {
        var ecb = mock(EcbFxRepository.class);
        when(ecb.ratesAt(FIXING)).thenReturn(ECB);
        var current = new CurrentFx(ecb);
        var before = current.latest(AS_OF);
        assertThat(before.between("TRY", "USD").convert(bd("1000"))).isEqualByComparingTo("25");
        assertThat(before.between("RUB", "USD")).isNull();

        var next = LocalDate.of(2026, 4, 7);
        when(ecb.ratesAt(next)).thenReturn(Map.of());
        var after = Instant.parse("2026-04-07T15:00:00Z");
        assertThat(current.latest(after).between("TRY", "USD")).isNull();
        when(ecb.ratesAt(next)).thenReturn(Map.of("USD", bd("1.25")));
        assertThat(current.latest(after).between("TRY", "USD")).isNull();
        assertThat(current.latest(after).between("EUR", "USD").convert(bd("100"))).isEqualByComparingTo("125");
        var identity = current.latest(after).between("RUB", "RUB");
        assertThat(identity.convert(bd("1.000000000000000001"))).isEqualTo(bd("1.000000000000000001"));
        assertThat(identity.fixingDate()).isNull();
    }

    @Test
    void recentXmlRejectsCorruptFixingInsteadOfKeepingSomeOfItsRates() throws Exception {
        var good = """
            <g:Envelope xmlns:g="http://www.gesmes.org/xml/2002-08-01" xmlns="http://www.ecb.int/vocabulary/2002-08-01/eurofxref">
              <Cube><Cube time="2026-04-02"><Cube currency="USD" rate="1.25"/><Cube currency="TRY" rate="50.00001"/></Cube></Cube>
            </g:Envelope>
            """;
        assertThat(EcbFxSync.parse(good.getBytes(StandardCharsets.UTF_8), FIXING).get(FIXING)).containsEntry("TRY", bd("50.00001"));
        for (var bad : new String[]{"NaN", "0", "Infinity", "-1", "1.0000000000000000001"}) {
            assertThatThrownBy(() -> EcbFxSync.parse(good.replace("50.00001", bad).getBytes(StandardCharsets.UTF_8), FIXING))
                .isInstanceOf(IllegalArgumentException.class);
        }
        assertThatThrownBy(() -> EcbFxSync.parse(good.replace("TRY", "USD").getBytes(StandardCharsets.UTF_8), FIXING))
            .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(
            () -> EcbFxSync.parse(good.replace("2026-04-02", "2026-04-03").getBytes(StandardCharsets.UTF_8), FIXING.plusDays(2)))
            .isInstanceOf(IllegalArgumentException.class);
    }

    private static BigDecimal bd(String value) {
        return new BigDecimal(value);
    }
}
