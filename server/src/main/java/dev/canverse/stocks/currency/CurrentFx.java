package dev.canverse.stocks.currency;

import dev.canverse.stocks.common.DecimalMath;
import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

public record CurrentFx(Map<String, Currency> currencies, Instant asOf) {
    private static final Duration MAX_AGE = Duration.ofHours(96);

    public static CurrentFx latest(CurrencyRepository repository, Instant asOf) {
        return new CurrentFx(repository.findAll().stream().collect(Collectors.toMap(Currency::getCode, Function.identity())), asOf);
    }

    public Rate between(String from, String to) {
        if (from.equals(to)) {
            return Rate.IDENTITY;
        }
        var source = currencies.get(from);
        var target = currencies.get(to);
        if (!eligible(source) || !eligible(target) || !source.getExchangeRateUpdatedAt().equals(target.getExchangeRateUpdatedAt())) {
            return null;
        }
        return new Rate(source.getExchangeRate(), target.getExchangeRate(), source.getExchangeRateUpdatedAt());
    }

    private boolean eligible(Currency currency) {
        if (currency == null || currency.getExchangeRate().signum() <= 0 || !currency.isActive()) {
            return false;
        }
        var time = currency.getExchangeRateUpdatedAt();
        return time.isAfter(Instant.EPOCH) && !time.isAfter(asOf) && !time.isBefore(asOf.minus(MAX_AGE));
    }

    public record Rate(BigDecimal source, BigDecimal target, Instant observedAt) {
        public static final Rate IDENTITY = new Rate(BigDecimal.ONE, BigDecimal.ONE, null);

        public BigDecimal convert(BigDecimal amount) {
            if (amount == null) {
                return null;
            }
            return observedAt == null ? amount : DecimalMath.divide(amount.multiply(target), source);
        }
    }
}
