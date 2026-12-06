package dev.canverse.stocks.investment.trade;

import static dev.canverse.stocks.investment.trade.Trade.Type.BUY;
import static dev.canverse.stocks.investment.trade.Trade.Type.SELL;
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

    @Test
    void pureSplitsBonusMultipliersAndReverseSplitsPreserveBasisAndDownstreamSales() {
        var initial = PositionCalculator.apply(PositionCalculator.Balance.EMPTY, BUY, decimal("10"), decimal("100")).balance();

        var twoForOne = PositionCalculator.adjustQuantity(initial, 1, 2);
        assertThat(twoForOne.quantity()).isEqualByComparingTo("20");
        assertThat(twoForOne.costBasis()).isEqualByComparingTo("1000");
        var avgAfterTwoForOne = dev.canverse.stocks.investment.position.PositionValuation.calculate(twoForOne.quantity(),
            twoForOne.costBasis(), decimal("55"));
        assertThat(avgAfterTwoForOne.averageAcquisitionPrice()).isEqualByComparingTo("50");

        var partialSale = PositionCalculator.apply(twoForOne, SELL, decimal("5"), decimal("55"));
        assertThat(partialSale.realizedProfit()).isEqualByComparingTo("25");
        assertThat(partialSale.balance().quantity()).isEqualByComparingTo("15");
        assertThat(partialSale.balance().costBasis()).isEqualByComparingTo("750");

        var fourForOne = PositionCalculator.adjustQuantity(partialSale.balance(), 1, 4);
        assertThat(fourForOne.quantity()).isEqualByComparingTo("60");
        assertThat(fourForOne.costBasis()).isEqualByComparingTo("750");

        var eightForOneBonus = PositionCalculator.adjustQuantity(fourForOne, 1, 8);
        assertThat(eightForOneBonus.quantity()).isEqualByComparingTo("480");
        assertThat(eightForOneBonus.costBasis()).isEqualByComparingTo("750");

        var oneForTenReverse = PositionCalculator.adjustQuantity(eightForOneBonus, 10, 1);
        assertThat(oneForTenReverse.quantity()).isEqualByComparingTo("48");
        assertThat(oneForTenReverse.costBasis()).isEqualByComparingTo("750");

        var closed = PositionCalculator.apply(oneForTenReverse, SELL, decimal("48"), decimal("20"));
        assertThat(closed.balance()).isEqualTo(PositionCalculator.Balance.EMPTY);
        assertThat(closed.realizedProfit()).isEqualByComparingTo("210");

        var reopened = PositionCalculator.apply(closed.balance(), BUY, decimal("0.125"), decimal("80")).balance();
        var fractionalReverse = PositionCalculator.adjustQuantity(reopened, 10, 1);
        assertThat(fractionalReverse.quantity()).isEqualByComparingTo("0.0125");
        assertThat(fractionalReverse.costBasis()).isEqualByComparingTo("10");
    }

    @Test
    void rejectsUnrepresentableOrInvalidQuantityAdjustmentsWithoutRounding() {
        var oneShare = new PositionCalculator.Balance(BigDecimal.ONE, decimal("100"));
        assertThatIllegalArgumentException().isThrownBy(() -> PositionCalculator.adjustQuantity(oneShare, 3, 1));
        assertThatIllegalArgumentException()
            .isThrownBy(() -> PositionCalculator.adjustQuantity(new PositionCalculator.Balance(decimal("1e-18"), BigDecimal.ONE), 2, 1));
        assertThatIllegalArgumentException().isThrownBy(
            () -> PositionCalculator.adjustQuantity(new PositionCalculator.Balance(decimal("99999999999999999999"), BigDecimal.ONE), 1, 2));
        assertThatIllegalArgumentException().isThrownBy(() -> PositionCalculator.adjustQuantity(PositionCalculator.Balance.EMPTY, 1, 2));
        assertThatIllegalArgumentException().isThrownBy(() -> PositionCalculator.adjustQuantity(oneShare, 2, 2));
        assertThatIllegalArgumentException().isThrownBy(() -> PositionCalculator.adjustQuantity(oneShare, 0, 2));
    }

    private static BigDecimal decimal(String value) {
        return new BigDecimal(value);
    }
}
