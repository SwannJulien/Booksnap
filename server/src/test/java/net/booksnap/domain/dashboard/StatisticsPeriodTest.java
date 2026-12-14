package net.booksnap.domain.dashboard;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import java.time.LocalDate;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

class StatisticsPeriodTest {

    static Stream<Arguments> firstDays() {
        return Stream.of(
                Arguments.of(StatisticsPeriod.week, "2026-12-13", "2026-12-07"),
                Arguments.of(StatisticsPeriod.week, "2026-12-14", "2026-12-14"),
                Arguments.of(StatisticsPeriod.month, "2026-12-13", "2026-12-01"),
                Arguments.of(StatisticsPeriod.quarter, "2026-12-13", "2026-10-01"),
                Arguments.of(StatisticsPeriod.quarter, "2027-02-10", "2027-01-01"),
                Arguments.of(StatisticsPeriod.school_year, "2026-12-13", "2026-09-01"),
                Arguments.of(StatisticsPeriod.school_year, "2026-09-01", "2026-09-01"),
                Arguments.of(StatisticsPeriod.school_year, "2026-08-31", "2025-09-01"),
                Arguments.of(StatisticsPeriod.school_year, "2027-02-10", "2026-09-01"));
    }

    @DisplayName("each period starts on the first day of the period containing the given day")
    @ParameterizedTest(name = "{0} containing {1} starts on {2}")
    @MethodSource("firstDays")
    void startsOnTheFirstDayOfThePeriodContainingToday(StatisticsPeriod period, String today, String firstDay) {
        assertThat(period.startOn(LocalDate.parse(today))).isEqualTo(LocalDate.parse(firstDay));
    }
}
