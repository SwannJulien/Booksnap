package net.booksnap.domain.dashboard;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.Month;
import java.time.temporal.TemporalAdjusters;

public enum StatisticsPeriod {
    week, month, quarter, school_year;

    // Fixed to September 1st until the school year dates become configurable (backlog)
    private static final Month SCHOOL_YEAR_START = Month.SEPTEMBER;

    public LocalDate startOn(LocalDate today) {
        return switch (this) {
            case week -> today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
            case month -> today.withDayOfMonth(1);
            case quarter -> LocalDate.of(today.getYear(), today.getMonth().firstMonthOfQuarter(), 1);
            case school_year -> {
                int year = today.getMonth().compareTo(SCHOOL_YEAR_START) >= 0 ? today.getYear() : today.getYear() - 1;
                yield LocalDate.of(year, SCHOOL_YEAR_START, 1);
            }
        };
    }
}
