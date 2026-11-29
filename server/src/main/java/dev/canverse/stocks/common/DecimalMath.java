package dev.canverse.stocks.common;

import java.math.BigDecimal;
import java.math.RoundingMode;

public final class DecimalMath {
    private static final int SCALE = 18;
    private static final RoundingMode ROUNDING_MODE = RoundingMode.HALF_EVEN;

    private DecimalMath() {}

    public static BigDecimal divide(BigDecimal dividend, BigDecimal divisor) {
        return dividend.divide(divisor, SCALE, ROUNDING_MODE);
    }

    public static BigDecimal percentageChange(BigDecimal current, BigDecimal previous) {
        if (previous == null || BigDecimal.ZERO.compareTo(previous) == 0) {
            return null;
        }

        var difference = current.subtract(previous);

        return divide(difference, previous.abs()).multiply(BigDecimal.valueOf(100));
    }
}
