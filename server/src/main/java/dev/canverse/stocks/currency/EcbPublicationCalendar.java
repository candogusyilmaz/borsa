package dev.canverse.stocks.currency;

import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.MonthDay;
import java.time.ZoneId;
import java.util.Set;

final class EcbPublicationCalendar {
    static final String ZONE = "Europe/Berlin";
    // Reference rates normally publish around 16:00 Frankfurt time. Allow an hour for publication.
    private static final LocalTime EXPECTED_BY = LocalTime.of(17, 0);
    private static final LocalDate FIRST_FIXING = LocalDate.of(1999, 1, 4);
    private static final Set<MonthDay> FIXED_CLOSURES = Set.of(MonthDay.of(1, 1), MonthDay.of(5, 1), MonthDay.of(12, 25),
        MonthDay.of(12, 26));

    private EcbPublicationCalendar() {}

    static LocalDate latestExpected(Instant asOf) {
        var local = asOf.atZone(ZoneId.of(ZONE));
        var day = local.toLocalDate();
        if (local.toLocalTime().isBefore(EXPECTED_BY)) {
            day = day.minusDays(1);
        }
        while (!day.isBefore(FIRST_FIXING) && !isPublicationDay(day)) {
            day = day.minusDays(1);
        }
        return day.isBefore(FIRST_FIXING) ? null : day;
    }

    // The ECB's 2000/2001 TARGET decisions and the published reference-rate archive establish the early exceptions.
    static boolean isPublicationDay(LocalDate day) {
        if (day.isBefore(FIRST_FIXING) || day.getDayOfWeek() == DayOfWeek.SATURDAY || day.getDayOfWeek() == DayOfWeek.SUNDAY) {
            return false;
        }
        var monthDay = MonthDay.from(day);
        if (day.getYear() == 1999) {
            return !monthDay.equals(MonthDay.of(12, 25)) && !monthDay.equals(MonthDay.of(12, 31));
        }
        if (FIXED_CLOSURES.contains(monthDay) || day.equals(LocalDate.of(2001, 12, 31))) {
            return false;
        }
        var easter = easterSunday(day.getYear());
        return !day.equals(easter.minusDays(2)) && !day.equals(easter.plusDays(1));
    }

    private static LocalDate easterSunday(int year) {
        // Gregorian computus.
        int golden = year % 19;
        int century = year / 100;
        int withinCentury = year % 100;
        int epact = (19 * golden + century - century / 4 - (century - (century + 8) / 25 + 1) / 3 + 15) % 30;
        int weekday = (32 + 2 * (century % 4) + 2 * (withinCentury / 4) - epact - withinCentury % 4) % 7;
        int correction = (golden + 11 * epact + 22 * weekday) / 451;
        int days = epact + weekday - 7 * correction + 114;
        return LocalDate.of(year, days / 31, days % 31 + 1);
    }
}
