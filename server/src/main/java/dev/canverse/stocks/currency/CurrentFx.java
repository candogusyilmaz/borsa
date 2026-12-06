package dev.canverse.stocks.currency;

import dev.canverse.stocks.common.DecimalMath;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.LinkedHashMap;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class CurrentFx {
    private final EcbFxRepository ecb;

    public Fixing latest(Instant asOf) {
        var date = EcbPublicationCalendar.latestExpected(asOf);
        return date == null ? Fixing.MISSING : new Fixing(date, ecb.ratesAt(date));
    }

    public Map<LocalDate, Fixing> historical(LocalDate from, LocalDate to) {
        var expectedByDay = new LinkedHashMap<LocalDate, LocalDate>();
        LocalDate minExpected = null;
        LocalDate maxExpected = null;
        for (var day = from; !day.isAfter(to); day = day.plusDays(1)) {
            var cutoff = day.plusDays(1).atStartOfDay(ZoneOffset.UTC).toInstant();
            var expected = EcbPublicationCalendar.latestExpected(cutoff);
            expectedByDay.put(day, expected);
            if (expected == null) {
                continue;
            }
            if (minExpected == null) {
                minExpected = expected;
            }
            maxExpected = expected;
        }
        var stored = minExpected == null ? Map.<LocalDate, Map<String, BigDecimal>>of() : ecb.ratesBetween(minExpected, maxExpected);
        var result = new LinkedHashMap<LocalDate, Fixing>(expectedByDay.size());
        expectedByDay.forEach((day, expected) -> {
            var rates = expected == null ? null : stored.get(expected);
            result.put(day, rates == null ? Fixing.MISSING : new Fixing(expected, rates));
        });
        return result;
    }

    public record Fixing(LocalDate date, Map<String, BigDecimal> ratesPerEuro) {
        private static final Fixing MISSING = new Fixing(null, Map.of());

        public Rate between(String from, String to) {
            if (from.equals(to)) {
                return Rate.IDENTITY;
            }
            if (date == null) {
                return null;
            }
            var source = "EUR".equals(from) ? BigDecimal.ONE : ratesPerEuro.get(from);
            var target = "EUR".equals(to) ? BigDecimal.ONE : ratesPerEuro.get(to);
            return source == null || target == null ? null : new Rate(source, target, date);
        }
    }

    public record Rate(BigDecimal source, BigDecimal target, LocalDate fixingDate) {
        private static final Rate IDENTITY = new Rate(BigDecimal.ONE, BigDecimal.ONE, null);

        public BigDecimal convert(BigDecimal amount) {
            return amount == null || this == IDENTITY ? amount : DecimalMath.divide(amount.multiply(target), source);
        }
    }
}
