package dev.canverse.stocks.common;

import java.math.BigDecimal;
import java.math.RoundingMode;

public final class DecimalMath {
    private static final int SCALE = 18;
    private static final RoundingMode ROUNDING = RoundingMode.HALF_UP;

    private DecimalMath() {}

    public static BigDecimal divide(BigDecimal dividend, BigDecimal divisor) {
        return dividend.divide(divisor, SCALE, ROUNDING);
    }

    public static BigDecimal round(BigDecimal value) {
        return value.setScale(SCALE, ROUNDING);
    }

    public static BigDecimal percent(BigDecimal amount, BigDecimal basis) {
        return amount != null && basis != null && basis.signum() > 0 ? divide(amount.movePointRight(2), basis) : null;
    }
}
