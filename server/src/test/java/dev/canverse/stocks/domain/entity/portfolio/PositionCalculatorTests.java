package dev.canverse.stocks.domain.entity.portfolio;

import static dev.canverse.stocks.domain.entity.portfolio.Transaction.Type.BUY;
import static dev.canverse.stocks.domain.entity.portfolio.Transaction.Type.SELL;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;

import java.math.BigDecimal;
import org.junit.jupiter.api.Test;

class PositionCalculatorTests {
    @Test
    void buysAndPartialSalesUseWeightedAverageBasis() {
        var first = PositionCalculator.apply(PositionCalculator.Balance.EMPTY, BUY, decimal("10"), decimal("50"));
        assertThat(first.balance().quantity()).isEqualByComparingTo("10");
        assertThat(first.balance().costBasis()).isEqualByComparingTo("500");

        var second = PositionCalculator.apply(first.balance(), BUY, decimal("10"), decimal("100"));
        var sale = PositionCalculator.apply(second.balance(), SELL, decimal("5"), decimal("110"));
        assertThat(sale.balance().quantity()).isEqualByComparingTo("15");
        assertThat(sale.balance().costBasis()).isEqualByComparingTo("1125");
        assertThat(sale.realizedProfit()).isEqualByComparingTo("175");
    }

    @Test
    void fractionalFullSaleClearsTheBalanceAndReopeningUsesNewBasis() {
        var buy = PositionCalculator.apply(PositionCalculator.Balance.EMPTY, BUY, decimal("0.125"), decimal("96.41"));
        assertThat(buy.balance().costBasis()).isEqualByComparingTo("12.05125");

        var closed = PositionCalculator.apply(buy.balance(), SELL, decimal("0.125000"), decimal("102"));
        assertThat(closed.realizedProfit()).isEqualByComparingTo("0.69875");
        assertThat(closed.balance().quantity()).isEqualTo(BigDecimal.ZERO);
        assertThat(closed.balance().costBasis()).isEqualTo(BigDecimal.ZERO);

        var reopened = PositionCalculator.apply(closed.balance(), BUY, decimal("0.01"), decimal("0.0000001"));
        assertThat(reopened.balance().quantity()).isEqualByComparingTo("0.01");
        assertThat(reopened.balance().costBasis()).isEqualByComparingTo("0.000000001");
    }

    @Test
    void roundedPartialReleaseAndFinalSaleAllocateTheEntireBasis() {
        var buy = PositionCalculator.apply(PositionCalculator.Balance.EMPTY, BUY, decimal("3"), decimal("0.333333333333333333"));
        var partial = PositionCalculator.apply(buy.balance(), SELL, BigDecimal.ONE, BigDecimal.ONE);
        var closed = PositionCalculator.apply(partial.balance(), SELL, decimal("2"), BigDecimal.ONE);
        assertThat(partial.realizedProfit().add(closed.realizedProfit())).isEqualByComparingTo("2.000000000000000001");
        assertThat(closed.balance().costBasis()).isEqualTo(BigDecimal.ZERO);
    }

    @Test
    void unsupportedAmountsAndOversoldSequencesAreRejected() {
        var empty = PositionCalculator.Balance.EMPTY;
        assertThatIllegalArgumentException().isThrownBy(() -> PositionCalculator.apply(empty, SELL, BigDecimal.ONE, BigDecimal.ONE));
        assertThatIllegalArgumentException().isThrownBy(() -> PositionCalculator.apply(empty, BUY, BigDecimal.ZERO, BigDecimal.ONE));
        assertThatIllegalArgumentException().isThrownBy(() -> PositionCalculator.apply(empty, BUY, BigDecimal.ONE, decimal("-1")));
        assertThatIllegalArgumentException().isThrownBy(() -> PositionCalculator.apply(empty, BUY, BigDecimal.ONE, decimal("1e-19")));
        assertThatIllegalArgumentException().isThrownBy(() -> PositionCalculator.apply(empty, BUY, decimal("1e10"), decimal("1e10")));
    }

    private static BigDecimal decimal(String value) {
        return new BigDecimal(value);
    }
}
