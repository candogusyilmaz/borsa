package dev.canverse.stocks.investment.position;

import dev.canverse.stocks.common.DecimalMath;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

public record SessionProfit(BigDecimal sessionProfit, BigDecimal committedCapital) {

    public static SessionProfit calculate(BigDecimal openingQuantity, BigDecimal openingPrice, BigDecimal endingQuantity,
        BigDecimal endingPrice, BigDecimal purchases, BigDecimal proceeds) {
        if (openingQuantity.signum() < 0 || endingQuantity.signum() < 0 || purchases.signum() < 0 || proceeds.signum() < 0) {
            throw new IllegalArgumentException("Session quantities and gross trade amounts must be nonnegative.");
        }
        var openingValue = PositionValuation.mark(openingQuantity, openingPrice);
        var endingValue = PositionValuation.mark(endingQuantity, endingPrice);
        return openingValue == null || endingValue == null
            ? null
            : new SessionProfit(endingValue.subtract(openingValue).subtract(purchases).add(proceeds), openingValue.add(purchases));
    }

    public BigDecimal capitalCommittedReturnPercentage() {
        return DecimalMath.percent(sessionProfit, committedCapital);
    }

    public static Summary summarize(Window window, List<SessionProfit> positions) {
        var profit = BigDecimal.ZERO;
        var capital = BigDecimal.ZERO;
        int covered = 0;
        for (var position : positions) {
            if (position != null) {
                profit = profit.add(position.sessionProfit());
                capital = capital.add(position.committedCapital());
                covered++;
            }
        }
        boolean complete = covered == positions.size();
        return new Summary(window, complete ? profit : null, complete ? DecimalMath.percent(profit, capital) : null, positions.size(),
            covered);
    }

    public record Window(String marketCode, LocalDate sessionDate, Instant startExclusive, Instant endInclusive) {}

    public record Summary(Window window, BigDecimal sessionProfit, BigDecimal capitalCommittedReturnPercentage, int eligiblePositionCount,
        int coveredPositionCount) {}
}
