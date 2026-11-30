package com.workspaceconnect.streak;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.util.Comparator;
import java.util.Set;

/**
 * Pure streak rules. A streak is a run of consecutive working days (Monday to Friday) with an office check-in.
 * Weekends are skipped and never break a streak. A working day without an office check-in breaks it, except today,
 * which stays open until the day is over. The input sets contain only days with an office check-in.
 */
public final class StreakCalculator {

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

    /** One person's standing in a month. {@code minutes} (time in the office) only breaks ties; it is never shown. */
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

    public static boolean isWorkday(LocalDate d) {
        DayOfWeek w = d.getDayOfWeek();
        return w != DayOfWeek.SATURDAY && w != DayOfWeek.SUNDAY;
    }

    /** The closest working day strictly before {@code d}. */
    public static LocalDate previousWorkday(LocalDate d) {
        LocalDate p = d.minusDays(1);
        while (!isWorkday(p)) {
            p = p.minusDays(1);
        }
        return p;
    }

    /**
     * Current streak. Today counts once there is an office check-in. Until then the streak stays alive on the days
     * before ({@code atRisk}). Counting stops at {@code earliest}.
     */
    public static Current current(Set<LocalDate> office, LocalDate today, LocalDate earliest) {
        boolean todayDone = office.contains(today);
        LocalDate cursor = todayDone ? today : previousWorkday(today);
        int n = 0;
        while (!cursor.isBefore(earliest) && office.contains(cursor)) {
            n++;
            cursor = previousWorkday(cursor);
        }
        return new Current(n, todayDone, n > 0 && isWorkday(today) && !todayDone);
    }

    /** Longest run of consecutive office working days inside {@code from..to}. Today, if still open, neither counts nor breaks. */
    public static int longestRun(Set<LocalDate> office, LocalDate from, LocalDate to, LocalDate today) {
        int best = 0;
        int run = 0;
        for (LocalDate d = from; !d.isAfter(to) && !d.isAfter(today); d = d.plusDays(1)) {
            if (!isWorkday(d)) {
                continue;
            }
            if (office.contains(d)) {
                run++;
                best = Math.max(best, run);
            } else if (!d.equals(today)) {
                run = 0;
            }
        }
        return best;
    }

    /** Office days out of the decided working days in {@code from..to}. */
    public static Tally tally(Set<LocalDate> office, LocalDate from, LocalDate to, LocalDate today) {
        int met = 0;
        int days = 0;
        for (LocalDate d = from; !d.isAfter(to) && !d.isAfter(today); d = d.plusDays(1)) {
            if (!isWorkday(d)) {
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
}
