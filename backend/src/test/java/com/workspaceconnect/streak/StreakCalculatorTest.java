package com.workspaceconnect.streak;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;
import java.util.HashSet;
import java.util.Set;
import org.junit.jupiter.api.Test;

class StreakCalculatorTest {

    // 2026-03-02 is a Monday.
    private static final LocalDate MON = LocalDate.of(2026, 3, 2);
    private static final LocalDate EARLIEST = LocalDate.of(2026, 1, 1);

    private static Set<LocalDate> days(LocalDate... d) {
        return new HashSet<>(Set.of(d));
    }

    @Test
    void consecutiveWorkingDaysBuildTheStreakAndTodayCountsOnceCheckedIn() {
        LocalDate wed = MON.plusDays(2);
        Set<LocalDate> office = days(MON, MON.plusDays(1), wed);
        StreakCalculator.Current c = StreakCalculator.current(office, wed, EARLIEST);
        assertThat(c.length()).isEqualTo(3);
        assertThat(c.todayDone()).isTrue();
        assertThat(c.atRisk()).isFalse();
    }

    @Test
    void streakStaysAliveButIsAtRiskUntilTodayIsCheckedIn() {
        LocalDate wed = MON.plusDays(2);
        StreakCalculator.Current c = StreakCalculator.current(days(MON, MON.plusDays(1)), wed, EARLIEST);
        assertThat(c.length()).isEqualTo(2);
        assertThat(c.todayDone()).isFalse();
        assertThat(c.atRisk()).isTrue();
    }

    @Test
    void aMissedWorkingDayBreaksTheStreak() {
        LocalDate thu = MON.plusDays(3);
        // Monday and Tuesday in the office, Wednesday missed, Thursday (today) checked in.
        StreakCalculator.Current c = StreakCalculator.current(days(MON, MON.plusDays(1), thu), thu, EARLIEST);
        assertThat(c.length()).isEqualTo(1);
    }

    @Test
    void aMissedYesterdayEndsTheStreakEvenBeforeTodayIsDecided() {
        LocalDate wed = MON.plusDays(2);
        StreakCalculator.Current c = StreakCalculator.current(days(MON), wed, EARLIEST);
        assertThat(c.length()).isZero();
        assertThat(c.atRisk()).isFalse();
    }

    @Test
    void weekendsDoNotBreakTheStreak() {
        LocalDate fri = MON.minusDays(3);
        Set<LocalDate> office = days(fri.minusDays(1), fri, MON);
        // Thursday, Friday, then Monday: the weekend in between is skipped.
        assertThat(StreakCalculator.current(office, MON, EARLIEST).length()).isEqualTo(3);
    }

    @Test
    void onAWeekendTheLastWorkingDayDecidesTheStreakAndNothingIsAtRisk() {
        LocalDate sat = MON.plusDays(5);
        Set<LocalDate> office = days(MON.plusDays(3), MON.plusDays(4));
        StreakCalculator.Current c = StreakCalculator.current(office, sat, EARLIEST);
        assertThat(c.length()).isEqualTo(2);
        assertThat(c.atRisk()).isFalse();
    }

    @Test
    void countingStopsAtTheEarliestDate() {
        Set<LocalDate> office = days(MON.minusDays(3), MON.minusDays(4), MON.minusDays(5), MON);
        assertThat(StreakCalculator.current(office, MON, MON.minusDays(4)).length()).isEqualTo(3);
    }

    @Test
    void longestRunSkipsWeekendsAndResetsOnAMissedDayButIgnoresAnOpenToday() {
        LocalDate wed = MON.plusDays(2);
        // Mon, Tue in the office, Wed (today) not yet: the run of 2 stands and today does not break it.
        assertThat(StreakCalculator.longestRun(days(MON, MON.plusDays(1)), MON, wed, wed)).isEqualTo(2);

        // Previous Thu, Fri and this Mon: three across a weekend, then Tue missed.
        Set<LocalDate> office = days(MON.minusDays(4), MON.minusDays(3), MON);
        assertThat(StreakCalculator.longestRun(office, MON.minusDays(7), MON.plusDays(4), MON.plusDays(4)))
                .isEqualTo(3);
    }

    @Test
    void tallyCountsDecidedWorkingDaysAndFlagsAPerfectPeriod() {
        LocalDate wed = MON.plusDays(2);
        StreakCalculator.Tally t = StreakCalculator.tally(days(MON, MON.plusDays(1)), MON, wed, wed);
        // Today (Wed) is still open, so only Mon and Tue are decided.
        assertThat(t.met()).isEqualTo(2);
        assertThat(t.days()).isEqualTo(2);
        assertThat(t.perfect()).isTrue();

        StreakCalculator.Tally withMiss = StreakCalculator.tally(days(MON), MON, wed, wed);
        assertThat(withMiss.met()).isEqualTo(1);
        assertThat(withMiss.days()).isEqualTo(2);
        assertThat(withMiss.perfect()).isFalse();
    }

    @Test
    void weekendDaysAreNotWorkdays() {
        assertThat(StreakCalculator.isWorkday(MON.minusDays(2))).isFalse();
        assertThat(StreakCalculator.isWorkday(MON.minusDays(1))).isFalse();
        assertThat(StreakCalculator.previousWorkday(MON)).isEqualTo(MON.minusDays(3));
    }

    @Test
    void equalStreaksAreSeparatedByOfficeDaysThenOfficeTimeAndOnlyIdenticalPeopleShareARank() {
        var a = new StreakCalculator.Score(1L, "Asha", 4, 6, 5000);
        var b = new StreakCalculator.Score(2L, "Bala", 4, 6, 5400);
        var c = new StreakCalculator.Score(3L, "Chen", 4, 6, 5400);
        var d = new StreakCalculator.Score(4L, "Dev", 5, 5, 100);
        var e = new StreakCalculator.Score(5L, "Esha", 4, 7, 100);

        var ordered = java.util.stream.Stream.of(a, b, c, d, e).sorted(StreakCalculator.RANKING).toList();
        // Longest streak first, then office days, then office time, then name.
        assertThat(ordered).extracting(StreakCalculator.Score::name).containsExactly("Dev", "Esha", "Bala", "Chen", "Asha");

        assertThat(StreakCalculator.tied(b, c)).isTrue();
        assertThat(StreakCalculator.tied(a, b)).isFalse();
    }
}
