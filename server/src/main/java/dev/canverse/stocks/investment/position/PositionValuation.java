package dev.canverse.stocks.investment.position;

import dev.canverse.stocks.common.DecimalMath;
import java.math.BigDecimal;

public record PositionValuation(BigDecimal marketValue, BigDecimal averageAcquisitionPrice, BigDecimal unrealizedProfit,
    BigDecimal unrealizedReturnPercentage) {

    public static PositionValuation calculate(BigDecimal quantity, BigDecimal basis, BigDecimal price) {
        var value = mark(quantity, price);
        var average = quantity.signum() > 0 ? DecimalMath.divide(basis, quantity) : null;
        var profit = value == null ? null : value.subtract(basis);
        return new PositionValuation(value, average, profit, DecimalMath.percent(profit, basis));
    }

    public static BigDecimal mark(BigDecimal quantity, BigDecimal price) {
        if (quantity.signum() == 0) {
            return BigDecimal.ZERO;
        }
        return price != null && price.signum() > 0 ? DecimalMath.round(quantity.multiply(price)) : null;
    }
}
