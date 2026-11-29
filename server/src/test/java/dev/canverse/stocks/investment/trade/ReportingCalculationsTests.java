package dev.canverse.stocks.investment.trade;

import static org.assertj.core.api.Assertions.assertThat;

import dev.canverse.stocks.investment.position.PositionValuation;
import dev.canverse.stocks.investment.position.SessionProfit;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class ReportingCalculationsTests {
    @ParameterizedTest
    @CsvSource({"10,10,0,0,20,1000,2.0000", "0,1,96.41,0,5.59,96.41,5.7982", "10,15,482.05,0,47.95,1482.05,3.2354",
        "0,3,292.82,0,13.18,292.82,4.5011", "10,7,0,303,17,1000,1.7000", "10,0,0,1010,10,1000,1.0000", "0,0,482.05,505,22.95,482.05,4.7609",
        "0,2,482.05,303,24.95,482.05,5.1758", "10,12,482.05,303,44.95,1482.05,3.0330", "0,0.125,12.05125,0,0.69875,12.05125,5.7982",
        "0,0,200,220,20,200,10.0000"})
    void calculatesSessionPnlAndCapitalCommittedReturn(BigDecimal opening, BigDecimal ending, BigDecimal buys, BigDecimal sales,
        BigDecimal profit, BigDecimal capital, BigDecimal percentage) {
        var result = SessionProfit.calculate(opening, decimal("100"), ending, decimal("102"), buys, sales);
        assertThat(result.sessionProfit()).isEqualByComparingTo(profit);
        assertThat(result.committedCapital()).isEqualByComparingTo(capital);
        assertThat(result.capitalCommittedReturnPercentage().setScale(4, java.math.RoundingMode.HALF_UP)).isEqualByComparingTo(percentage);
    }

    @Test
    void sessionUsesZeroOnlyForZeroExposureAndRequiresCompleteAggregation() {
        var flat = SessionProfit.calculate(BigDecimal.ZERO, null, BigDecimal.ZERO, null, BigDecimal.ZERO, BigDecimal.ZERO);
        assertThat(flat.sessionProfit()).isEqualByComparingTo("0");
        assertThat(flat.capitalCommittedReturnPercentage()).isNull();
        assertThat(SessionProfit.calculate(BigDecimal.ONE, null, BigDecimal.ZERO, null, BigDecimal.ZERO, decimal("101"))).isNull();
        assertThat(SessionProfit.calculate(BigDecimal.ZERO, null, BigDecimal.ONE, null, decimal("96.41"), BigDecimal.ZERO)).isNull();

        var opened = SessionProfit.calculate(BigDecimal.ZERO, null, BigDecimal.ONE, decimal("102"), decimal("96.41"), BigDecimal.ZERO);
        var prior = SessionProfit.calculate(decimal("10"), decimal("100"), decimal("10"), decimal("102"), BigDecimal.ZERO, BigDecimal.ZERO);
        var window = new SessionProfit.Window("BIST", LocalDate.parse("2026-11-24"), Instant.parse("2026-11-23T15:10:00Z"),
            Instant.parse("2026-11-24T13:00:00Z"));
        var complete = SessionProfit.summarize(window, List.of(opened, prior));
        assertThat(complete.sessionProfit()).isEqualByComparingTo("25.59");
        assertThat(complete.capitalCommittedReturnPercentage()).isEqualByComparingTo("2.333980901305168687");
        var partial = SessionProfit.summarize(window, Arrays.asList(opened, null));
        assertThat(partial.coveredPositionCount()).isEqualTo(1);
        assertThat(partial.eligiblePositionCount()).isEqualTo(2);
        assertThat(partial.sessionProfit()).isNull();
        assertThat(partial.capitalCommittedReturnPercentage()).isNull();
    }

    @Test
    void positionValuationUsesRemainingBasisAndPreservesUnknowns() {
        var holding = PositionValuation.calculate(decimal("3"), decimal("100"), decimal("40"));
        assertThat(holding.marketValue()).isEqualByComparingTo("120");
        assertThat(holding.averageAcquisitionPrice()).isEqualByComparingTo("33.333333333333333333");
        assertThat(holding.unrealizedProfit()).isEqualByComparingTo("20");
        assertThat(holding.unrealizedReturnPercentage()).isEqualByComparingTo("20");
        assertThat(PositionValuation.calculate(BigDecimal.ONE, BigDecimal.ZERO, decimal("9")).unrealizedReturnPercentage()).isNull();
        assertThat(PositionValuation.calculate(BigDecimal.ONE, decimal("1"), null).marketValue()).isNull();
        var flat = PositionValuation.calculate(BigDecimal.ZERO, BigDecimal.ZERO, null);
        assertThat(flat.marketValue()).isEqualByComparingTo("0");
        assertThat(flat.unrealizedProfit()).isEqualByComparingTo("0");
        assertThat(flat.averageAcquisitionPrice()).isNull();
    }

    private static BigDecimal decimal(String value) {
        return new BigDecimal(value);
    }
}
