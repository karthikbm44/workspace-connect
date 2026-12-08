package com.workspaceconnect.streak;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Set;

/**
 * Pure streak rules. A streak is a run of consecutive working days (Monday to Friday, minus holidays) with a
 * completed office day (checked in and checked out). Weekends and holidays are skipped and never break a streak. A
 * working day without one breaks it, except today, which stays open until the day is over. A streak has no upper
 * limit: it keeps growing until it breaks, then starts again from zero.
 *
 * <p>A <em>restored</em> day (see {@link #restorableGap}) bridges a missed working day: it neither breaks the streak
 * nor adds to its length. The input sets contain only completed office days and restored days.
 */
public final class StreakCalculator {

    /** The most missed working days one restore can cover. */
    static final int RESTORE_MAX_DAYS = 3;
    /** A missed day can only be restored within this many calendar days. */
    static final int RESTORE_WITHIN_DAYS = 14;

    private StreakCalculator() {
    }

    /**
     * The current streak as of a date. {@code todayDone} means today already has an office check-in.
     * {@code atRisk} means there is a streak, today is a working day and it is not yet kept alive by a check-in.
     */
    public record Current(int length, boolean todayDone, boolean atRisk) {
    }

    /** Office days out of the working days that have been decided in a period (today counts only once checked in). */
    public record Tally(int met, int days) {
        public boolean perfect() {
            return days > 0 && met == days;
        }
    }

    /** One person's standing in a period. {@code minutes} (time in the office) only breaks ties; it is never shown. */
    public record Score(Long userId, String name, int longest, int daysMet, long minutes) {
    }

    /** Longest streak, then office days, then total office time, then name (so the order is always stable). */
    public static final Comparator<Score> RANKING = Comparator.comparingInt(Score::longest).reversed()
            .thenComparing(Comparator.comparingInt(Score::daysMet).reversed())
            .thenComparing(Comparator.comparingLong(Score::minutes).reversed())
            .thenComparing(s -> s.name().toLowerCase());

    /** Two people share a rank only when streak, office days and office time are all identical. */
    public static boolean tied(Score a, Score b) {
        return a.longest() == b.longest() && a.daysMet() == b.daysMet() && a.minutes() == b.minutes();
    }

    private static boolean kept(Set<LocalDate> office, Set<LocalDate> restored, LocalDate d) {
        return office.contains(d) || restored.contains(d);
    }

    /**
     * Current streak, counted back as far as the data goes. Today counts once there is an office check-in. Until
     * then the streak stays alive on the days before ({@code atRisk}).
     */
    public static Current current(WorkCalendar cal, Set<LocalDate> office, Set<LocalDate> restored, LocalDate today) {
        boolean todayDone = office.contains(today);
        LocalDate cursor = todayDone ? today : cal.previousWorkday(today);
        int n = 0;
        while (kept(office, restored, cursor)) {
            if (office.contains(cursor)) {
                n++;
            }
            cursor = cal.previousWorkday(cursor);
        }
        return new Current(n, todayDone, n > 0 && cal.isWorkday(today) && !todayDone);
    }

    /**
     * Longest run of consecutive office working days inside {@code from..to}. Today, if still open, neither counts
     * nor breaks. A restored day does not break the run.
     */
    public static int longestRun(WorkCalendar cal, Set<LocalDate> office, Set<LocalDate> restored, LocalDate from,
                                 LocalDate to, LocalDate today) {
        int best = 0;
        int run = 0;
        for (LocalDate d = from; !d.isAfter(to) && !d.isAfter(today); d = d.plusDays(1)) {
            if (!cal.isWorkday(d)) {
                continue;
            }
            if (office.contains(d)) {
                run++;
                best = Math.max(best, run);
            } else if (!d.equals(today) && !restored.contains(d)) {
                run = 0;
            }
        }
        return best;
    }

    /** Office days out of the decided working days in {@code from..to}. */
    public static Tally tally(WorkCalendar cal, Set<LocalDate> office, LocalDate from, LocalDate to,
                              LocalDate today) {
        int met = 0;
        int days = 0;
        for (LocalDate d = from; !d.isAfter(to) && !d.isAfter(today); d = d.plusDays(1)) {
            if (!cal.isWorkday(d)) {
                continue;
            }
            if (office.contains(d)) {
                met++;
                days++;
            } else if (!d.equals(today)) {
                days++;
            }
        }
        return new Tally(met, days);
    }

    /**
     * The missed working days that can be restored, newest first, or an empty list. This is the run of missed days
     * right before the current streak (or right before today when the streak is already broken). It must be at most
     * {@link #RESTORE_MAX_DAYS} days long, be recent ({@link #RESTORE_WITHIN_DAYS}), and follow an office day, so
     * there is a streak to save.
     */
    public static List<LocalDate> restorableGap(WorkCalendar cal, Set<LocalDate> office, Set<LocalDate> restored,
                                                LocalDate today) {
        LocalDate c = office.contains(today) ? today : cal.previousWorkday(today);
        while (kept(office, restored, c)) {
            c = cal.previousWorkday(c);
        }
        List<LocalDate> gap = new ArrayList<>();
        while (!kept(office, restored, c)) {
            gap.add(c);
            if (gap.size() > RESTORE_MAX_DAYS) {
                return List.of();
            }
            c = cal.previousWorkday(c);
        }
        boolean recent = !gap.get(0).isBefore(today.minusDays(RESTORE_WITHIN_DAYS));
        return recent && office.contains(c) ? gap : List.of();
    }
}
