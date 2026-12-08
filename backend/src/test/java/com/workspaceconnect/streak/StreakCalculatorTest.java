package com.workspaceconnect.streak;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

class StreakCalculatorTest {

    // 2026-03-02 is a Monday.
    private static final LocalDate MON = LocalDate.of(2026, 3, 2);
    private static final Set<LocalDate> NONE = Set.of();

    private static final WorkCalendar CAL = new WorkCalendar(new StreakProperties(List.of()));

    private static Set<LocalDate> days(LocalDate... d) {
        return new HashSet<>(Set.of(d));
    }

    private static StreakCalculator.Current current(Set<LocalDate> office, LocalDate today) {
        return StreakCalculator.current(CAL, office, NONE, today);
    }

    @Test
    void consecutiveWorkingDaysBuildTheStreakAndTodayCountsOnceCheckedIn() {
        LocalDate wed = MON.plusDays(2);
        StreakCalculator.Current c = current(days(MON, MON.plusDays(1), wed), wed);
        assertThat(c.length()).isEqualTo(3);
        assertThat(c.todayDone()).isTrue();
        assertThat(c.atRisk()).isFalse();
    }

    @Test
    void streakStaysAliveButIsAtRiskUntilTodayIsCheckedIn() {
        LocalDate wed = MON.plusDays(2);
        StreakCalculator.Current c = current(days(MON, MON.plusDays(1)), wed);
        assertThat(c.length()).isEqualTo(2);
        assertThat(c.todayDone()).isFalse();
        assertThat(c.atRisk()).isTrue();
    }

    @Test
    void aMissedWorkingDayBreaksTheStreakAndItStartsAgain() {
        LocalDate thu = MON.plusDays(3);
        // Monday and Tuesday in the office, Wednesday missed, Thursday (today) checked in.
        assertThat(current(days(MON, MON.plusDays(1), thu), thu).length()).isEqualTo(1);
    }

    @Test
    void aMissedYesterdayEndsTheStreakEvenBeforeTodayIsDecided() {
        LocalDate wed = MON.plusDays(2);
        StreakCalculator.Current c = current(days(MON), wed);
        assertThat(c.length()).isZero();
        assertThat(c.atRisk()).isFalse();
    }

    @Test
    void weekendsDoNotBreakTheStreak() {
        LocalDate fri = MON.minusDays(3);
        // Thursday, Friday, then Monday: the weekend in between is skipped.
        assertThat(current(days(fri.minusDays(1), fri, MON), MON).length()).isEqualTo(3);
    }

    @Test
    void onAWeekendTheLastWorkingDayDecidesTheStreakAndNothingIsAtRisk() {
        LocalDate sat = MON.plusDays(5);
        StreakCalculator.Current c = current(days(MON.plusDays(3), MON.plusDays(4)), sat);
        assertThat(c.length()).isEqualTo(2);
        assertThat(c.atRisk()).isFalse();
    }

    @Test
    void aStreakHasNoUpperBoundNotMonthQuarterOrYear() {
        // 400 consecutive working days back from a Friday, far more than a year.
        LocalDate fri = MON.plusDays(4);
        Set<LocalDate> office = new HashSet<>();
        LocalDate d = fri;
        for (int i = 0; i < 400; i++) {
            office.add(d);
            d = CAL.previousWorkday(d);
        }
        assertThat(current(office, fri).length()).isEqualTo(400);
        assertThat(StreakCalculator.longestRun(CAL, office, NONE, d, fri, fri)).isEqualTo(400);
    }

    @Test
    void holidaysAreSkippedLikeWeekendsAndNeverBreakAStreak() {
        LocalDate tue = MON.plusDays(1);
        WorkCalendar withHoliday = new WorkCalendar(new StreakProperties(List.of(tue.toString())));
        assertThat(withHoliday.isWorkday(tue)).isFalse();
        assertThat(withHoliday.previousWorkday(MON.plusDays(2))).isEqualTo(MON);
        // Monday, (Tuesday holiday), Wednesday: the streak runs across the holiday.
        LocalDate wed = MON.plusDays(2);
        assertThat(StreakCalculator.current(withHoliday, days(MON, wed), NONE, wed).length()).isEqualTo(2);
        // A holiday never counts as a decided working day either.
        assertThat(StreakCalculator.tally(withHoliday, days(MON, wed), MON, wed, wed).days()).isEqualTo(2);
    }

    @Test
    void longestRunSkipsWeekendsAndResetsOnAMissedDayButIgnoresAnOpenToday() {
        LocalDate wed = MON.plusDays(2);
        // Mon, Tue in the office, Wed (today) not yet: the run of 2 stands and today does not break it.
        assertThat(StreakCalculator.longestRun(CAL, days(MON, MON.plusDays(1)), NONE, MON, wed, wed)).isEqualTo(2);

        // Previous Thu, Fri and this Mon: three across a weekend, then Tue missed.
        Set<LocalDate> office = days(MON.minusDays(4), MON.minusDays(3), MON);
        assertThat(StreakCalculator.longestRun(CAL, office, NONE, MON.minusDays(7), MON.plusDays(4), MON.plusDays(4)))
                .isEqualTo(3);
    }

    @Test
    void tallyCountsDecidedWorkingDaysAndFlagsAPerfectPeriod() {
        LocalDate wed = MON.plusDays(2);
        StreakCalculator.Tally t = StreakCalculator.tally(CAL, days(MON, MON.plusDays(1)), MON, wed, wed);
        // Today (Wed) is still open, so only Mon and Tue are decided.
        assertThat(t.met()).isEqualTo(2);
        assertThat(t.days()).isEqualTo(2);
        assertThat(t.perfect()).isTrue();

        StreakCalculator.Tally withMiss = StreakCalculator.tally(CAL, days(MON), MON, wed, wed);
        assertThat(withMiss.met()).isEqualTo(1);
        assertThat(withMiss.days()).isEqualTo(2);
        assertThat(withMiss.perfect()).isFalse();
    }

    @Test
    void weekendDaysAreNotWorkdays() {
        assertThat(CAL.isWorkday(MON.minusDays(2))).isFalse();
        assertThat(CAL.isWorkday(MON.minusDays(1))).isFalse();
        assertThat(CAL.previousWorkday(MON)).isEqualTo(MON.minusDays(3));
    }

    @Test
    void aRestoredDayBridgesTheGapWithoutAddingToTheStreak() {
        LocalDate thu = MON.plusDays(3);
        // Mon, Tue in the office, Wed missed (sick) and restored, Thu in the office.
        Set<LocalDate> office = days(MON, MON.plusDays(1), thu);
        Set<LocalDate> restored = days(MON.plusDays(2));
        assertThat(StreakCalculator.current(CAL, office, restored, thu).length()).isEqualTo(3);
        assertThat(StreakCalculator.longestRun(CAL, office, restored, MON, thu, thu)).isEqualTo(3);
        // Without the restore the streak is only Thursday.
        assertThat(StreakCalculator.current(CAL, office, NONE, thu).length()).isEqualTo(1);
    }

    @Test
    void theMissedDaysBeforeTheStreakCanBeRestored() {
        LocalDate thu = MON.plusDays(3);
        // Mon in the office, Tue and Wed missed, Thu in the office: the two missed days are restorable.
        List<LocalDate> gap = StreakCalculator.restorableGap(CAL, days(MON, thu), NONE, thu);
        assertThat(gap).containsExactly(MON.plusDays(2), MON.plusDays(1));
    }

    @Test
    void nothingToRestoreWhenTheStreakIsIntactOrTheGapIsTooLongOrThereWasNoStreak() {
        LocalDate fri = MON.plusDays(4);
        // Intact streak up to yesterday: nothing was missed.
        assertThat(StreakCalculator.restorableGap(CAL, days(MON, MON.plusDays(1), MON.plusDays(2), MON.plusDays(3)),
                NONE, fri)).isEmpty();
        // Four missed days in a row is more than one restore can cover.
        assertThat(StreakCalculator.restorableGap(CAL, days(MON.minusDays(3)), NONE, fri)).isEmpty();
        // Nobody ever came in: there is no streak to save.
        assertThat(StreakCalculator.restorableGap(CAL, NONE, NONE, fri)).isEmpty();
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
