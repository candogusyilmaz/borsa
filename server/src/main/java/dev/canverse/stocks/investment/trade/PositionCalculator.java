package dev.canverse.stocks.investment.trade;

import dev.canverse.stocks.common.DecimalMath;
import java.math.BigDecimal;
import java.math.RoundingMode;

public final class PositionCalculator {
    private static final int SCALE = 18;
    private static final int INTEGER_DIGITS = 20;
    private static final RoundingMode ROUNDING = RoundingMode.HALF_UP;
    private static final RoundingMode ROUNDING_EXACT = RoundingMode.UNNECESSARY;

    private PositionCalculator() {}

    public record Balance(BigDecimal quantity, BigDecimal costBasis) {
        public static final Balance EMPTY = new Balance(BigDecimal.ZERO, BigDecimal.ZERO);

        public boolean matches(BigDecimal storedQuantity, BigDecimal storedBasis) {
            return quantity.compareTo(storedQuantity) == 0 && costBasis.compareTo(storedBasis) == 0;
        }
    }

    public record Result(Balance balance, BigDecimal realizedProfit, BigDecimal returnPercentage) {}

    public static Result apply(Balance previous, Trade.Type type, BigDecimal quantity, BigDecimal price) {
        validateInput(quantity);
        validateInput(price);
        var proceeds = gross(quantity, price);

        return switch (type) {
            case BUY -> new Result(new Balance(requireStorageRange(previous.quantity().add(quantity)),
                requireStorageRange(previous.costBasis().add(proceeds))), null, null);
            case SELL -> sell(previous, quantity, proceeds);
        };
    }

    public static BigDecimal gross(BigDecimal quantity, BigDecimal price) {
        return DecimalMath.round(quantity.multiply(price));
    }

    public static Balance adjustQuantity(Balance previous, long oldUnits, long newUnits) {
        if (previous.quantity().signum() <= 0) {
            throw new AdjustmentFailure(true, null);
        }
        if (oldUnits <= 0 || newUnits <= 0 || oldUnits == newUnits) {
            throw new IllegalArgumentException("Adjustment ratio units must be positive and unequal.");
        }
        BigDecimal adjusted;
        try {
            adjusted = previous.quantity()
                .multiply(BigDecimal.valueOf(newUnits))
                .divide(BigDecimal.valueOf(oldUnits), SCALE, ROUNDING_EXACT)
                .stripTrailingZeros();
        } catch (ArithmeticException ex) {
            throw new AdjustmentFailure(false, ex);
        }
        if (adjusted.scale() < 0) {
            adjusted = adjusted.setScale(0);
        }
        if ((long) adjusted.precision() - adjusted.scale() > INTEGER_DIGITS) {
            throw new AdjustmentFailure(false, null);
        }
        return new Balance(adjusted, previous.costBasis());
    }

    static final class AdjustmentFailure extends IllegalArgumentException {
        final boolean zeroExposure;

        private AdjustmentFailure(boolean zeroExposure, Throwable cause) {
            super(zeroExposure
                ? "Cannot apply a quantity adjustment to a zero position balance."
                : "Split entitlement is not exactly representable in numeric(38,18).", cause);
            this.zeroExposure = zeroExposure;
        }
    }

    private static Result sell(Balance previous, BigDecimal quantity, BigDecimal proceeds) {
        int comparison = quantity.compareTo(previous.quantity());
        if (comparison > 0) {
            throw new IllegalArgumentException("The trade history would sell more units than held at that time.");
        }

        var released = comparison == 0
            ? previous.costBasis()
            : previous.costBasis().multiply(quantity).divide(previous.quantity(), SCALE, ROUNDING);
        var remaining = comparison == 0
            ? Balance.EMPTY
            : new Balance(previous.quantity().subtract(quantity), previous.costBasis().subtract(released));
        var profit = requireStorageRange(proceeds.subtract(released));
        var percent = released.signum() == 0 ? null : profit.movePointRight(2).divide(released, SCALE, ROUNDING);
        return new Result(remaining, profit, percent);
    }

    private static void validateInput(BigDecimal value) {
        if (value == null || value.signum() <= 0 || value.stripTrailingZeros().scale() > SCALE) {
            throw new IllegalArgumentException("Trade quantity and price must be positive with at most 18 decimal places.");
        }
        requireStorageRange(value);
    }

    private static BigDecimal requireStorageRange(BigDecimal value) {
        if ((long) value.precision() - value.scale() > INTEGER_DIGITS) {
            throw new IllegalArgumentException("Trade amounts exceed the supported decimal range.");
        }
        return value;
    }
}
