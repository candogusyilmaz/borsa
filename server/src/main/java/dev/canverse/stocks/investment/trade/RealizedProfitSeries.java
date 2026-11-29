package dev.canverse.stocks.investment.trade;

import dev.canverse.stocks.common.BadRequestException;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import java.math.BigDecimal;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.TemporalAdjusters;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;
import java.util.stream.Collectors;

public record RealizedProfitSeries(@NotNull String currencyCode, @NotNull String zone, @NotNull LocalDate from, @NotNull LocalDate to,
    LocalDate previousAnchor, LocalDate nextAnchor, @NotNull RealizedProfitRepository.Amount total, @NotNull List<Point> points) {

    public enum Range {
        WEEK, YEAR, THREE_MONTHS, SIX_MONTHS, ALL
    }

    public enum Grouping {
        DAY, WEEK, MONTH
    }

    public record Point(@NotNull LocalDate startDate, @Schema(nullable = true) BigDecimal profit,
        @Schema(nullable = true) BigDecimal cumulativeProfit, @NotNull long saleCount, @NotNull long coveredSaleCount) {}

    public static RealizedProfitSeries read(RealizedProfitRepository repository, long userId, List<Long> portfolioIds, String currency,
        ZoneId zone, LocalDate today, Range range, LocalDate requestedAnchor, Grouping grouping) {
        var firstSale = repository.firstSaleDate(userId, portfolioIds, currency, zone);
        var anchor = requestedAnchor == null ? today : requestedAnchor;
        if (anchor.isAfter(today) || anchor.getYear() < 1 || anchor.getYear() > 9998) {
            throw new BadRequestException("The reporting period is outside the supported date range.");
        }
        var week = anchor.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
        var from = switch (range) {
            case WEEK -> week;
            case YEAR -> anchor.withDayOfYear(1);
            case THREE_MONTHS -> today.minusMonths(3);
            case SIX_MONTHS -> today.minusMonths(6);
            case ALL -> firstSale == null ? today : firstSale;
        };
        var to = switch (range) {
            case WEEK -> week.plusWeeks(1);
            case YEAR -> from.plusYears(1);
            default -> today.plusDays(1);
        };
        var group = switch (range) {
            case WEEK -> Grouping.DAY;
            case YEAR -> Grouping.MONTH;
            default -> grouping;
        };
        var buckets = repository
            .buckets(userId, portfolioIds, currency, zone, group.name().toLowerCase(java.util.Locale.ROOT),
                from.atStartOfDay(zone).toOffsetDateTime(), to.atStartOfDay(zone).toOffsetDateTime())
            .stream()
            .collect(Collectors.toMap(RealizedProfitRepository.Bucket::startDate, Function.identity()));
        var previous = switch (range) {
            case WEEK -> firstSale != null && firstSale.isBefore(from) ? from.minusWeeks(1) : null;
            case YEAR -> firstSale != null && firstSale.isBefore(from) ? from.minusYears(1) : null;
            default -> null;
        };
        var next = (range == Range.WEEK || range == Range.YEAR) && !to.isAfter(today) ? to : null;

        var points = new ArrayList<Point>();
        var running = BigDecimal.ZERO;
        long sales = 0;
        long covered = 0;
        var start = switch (group) {
            case DAY -> from;
            case WEEK -> from.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
            case MONTH -> from.withDayOfMonth(1);
        };
        for (var date = start; date.isBefore(to);date = switch (group) {
            case DAY -> date.plusDays(1);
            case WEEK -> date.plusWeeks(1);
            case MONTH -> date.plusMonths(1);
        }) {
            var bucket = buckets.get(date);
            var amount = bucket == null ? RealizedProfitRepository.Amount.EMPTY : bucket.amount();
            sales += amount.saleCount();
            covered += amount.coveredSaleCount();
            running = running == null || amount.profit() == null ? null : running.add(amount.profit());
            points.add(new Point(date, amount.profit(), running, amount.saleCount(), amount.coveredSaleCount()));
        }
        return new RealizedProfitSeries(currency, zone.getId(), from, to, previous, next,
            new RealizedProfitRepository.Amount(running, sales, covered), points);
    }
}
