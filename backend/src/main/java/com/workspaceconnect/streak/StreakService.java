package com.workspaceconnect.streak;

import com.workspaceconnect.attendance.AttendanceRepository;
import com.workspaceconnect.attendance.AttendanceSession;
import com.workspaceconnect.attendance.AttendanceStatus;
import com.workspaceconnect.attendance.WorkMode;
import com.workspaceconnect.common.OfficeClock;
import com.workspaceconnect.common.exception.ApiException;
import com.workspaceconnect.notification.NotificationService;
import com.workspaceconnect.social.SocialService;
import com.workspaceconnect.social.post.Post;
import com.workspaceconnect.social.post.PostRepository;
import com.workspaceconnect.user.User;
import com.workspaceconnect.user.UserRepository;
import java.time.DayOfWeek;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.format.TextStyle;
import java.time.temporal.TemporalAdjusters;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Streaks are derived from attendance records.
 *
 * <p>A streak is a run of consecutive working days (Monday to Friday, minus the configured holidays) with a completed
 * office day: checked in and checked out with the QR code. Anyone who has not checked in is treated as working from
 * home. Weekends and holidays are skipped. A streak has no upper bound: it keeps growing until a working day is
 * missed, then starts again from zero. Once a month a person can restore a short run of missed days (for example
 * sick leave) so the streak carries on.
 *
 * <p>The weekly and monthly leaderboards only use days the person chose to share with teammates. Streaks are for fun
 * and recognition; they are not a performance measure.
 */
@Service
public class StreakService {

    static final int HALL_OF_FAME_MONTHS = 3;
    static final long MAX_DAY_MINUTES = 16 * 60;
    static final int PODIUM = 3;
    static final int LEADERBOARD_SIZE = 10;
    /** Working days in a row for the "two weeks" badge. */
    static final int TWO_WEEKS = 10;
    static final int UNSTOPPABLE = 30;
    static final int[] MILESTONES = {TWO_WEEKS, UNSTOPPABLE, 50, 100};
    private static final LocalDate BEGINNING = LocalDate.of(2000, 1, 1);

    public record Badge(String code, String label, String description, boolean earned) {
    }

    /** {@code daysMet} counts office days; {@code perfect} means every decided working day was one. */
    public record Entry(int rank, Long userId, String fullName, int longestStreak, int daysMet, boolean perfect,
                        boolean me) {
    }

    /** {@code days} is the number of working days in the whole month (holidays excluded). */
    public record Month(String month, int days, boolean closed, List<Entry> entries) {
    }

    /**
     * The current week, Monday to Sunday ({@code start} and {@code end} are dates). {@code days} is the number of
     * working days in the whole week (5, fewer when there are holidays).
     */
    public record Week(String start, String end, int days, List<Entry> entries) {
    }

    /**
     * Whether a restore is possible now. {@code days} are the missed working days it would cover;
     * {@code usedThisMonth} means the one restore of this month has been used.
     */
    public record Restore(boolean available, boolean usedThisMonth, List<LocalDate> days) {
    }

    public record Me(int currentStreak, boolean todayDone, boolean atRisk, int longestThisMonth,
                     int daysMetThisMonth, int daysThisMonth, int bestStreak, Integer rank, Integer weekRank,
                     Integer nextMilestone, int perfectMonths, List<Badge> badges, Restore restore) {
    }

    public record Overview(Me me, Week week, Month current, List<Month> hallOfFame) {
    }

    private final AttendanceRepository attendance;
    private final StreakRestoreRepository restores;
    private final UserRepository users;
    private final PostRepository posts;
    private final SocialService social;
    private final NotificationService notifications;
    private final OfficeClock clock;
    private final WorkCalendar cal;

    public StreakService(AttendanceRepository attendance, StreakRestoreRepository restores, UserRepository users,
                         PostRepository posts, SocialService social, NotificationService notifications,
                         OfficeClock clock, WorkCalendar cal) {
        this.attendance = attendance;
        this.restores = restores;
        this.users = users;
        this.posts = posts;
        this.social = social;
        this.notifications = notifications;
        this.clock = clock;
        this.cal = cal;
    }

    /**
     * Office days per person: {@code shared} for the leaderboards, {@code sharedMinutes} is the time spent in the
     * office on each shared day (it only breaks ranking ties), {@code restored} are the restored days.
     */
    private record Days(Map<Long, Set<LocalDate>> shared, Map<Long, Map<LocalDate, Long>> sharedMinutes,
                        Map<Long, Set<LocalDate>> restored) {
    }

    private Days load(LocalDate earliest, LocalDate latest) {
        Map<Long, Set<LocalDate>> shared = new HashMap<>();
        Map<Long, Map<LocalDate, Long>> minutes = new HashMap<>();
        for (AttendanceSession s : attendance.findByWorkDateBetween(earliest, latest)) {
            if (counts(s) && s.isShared()) {
                shared.computeIfAbsent(s.getUserId(), k -> new HashSet<>()).add(s.getWorkDate());
                minutes.computeIfAbsent(s.getUserId(), k -> new HashMap<>()).put(s.getWorkDate(), officeMinutes(s));
            }
        }
        Map<Long, Set<LocalDate>> restored = new HashMap<>();
        for (StreakRestore r : restores.findByMissedDateBetween(earliest, latest)) {
            restored.computeIfAbsent(r.getUserId(), k -> new HashSet<>()).add(r.getMissedDate());
        }
        return new Days(shared, minutes, restored);
    }

    /** All of one person's office days, however far back (for their own, unbounded streak). */
    private Set<LocalDate> officeDays(Long userId, LocalDate today) {
        Set<LocalDate> days = new HashSet<>();
        for (AttendanceSession s : attendance.findByUserIdAndWorkDateBetweenOrderByWorkDateAsc(userId, BEGINNING,
                today)) {
            if (counts(s)) {
                days.add(s.getWorkDate());
            }
        }
        return days;
    }

    private Set<LocalDate> restoredDays(Long userId) {
        Set<LocalDate> days = new HashSet<>();
        restores.findByUserId(userId).forEach(r -> days.add(r.getMissedDate()));
        return days;
    }

    /**
     * Time in the office for one day, in minutes. Working from home counts as zero. A day that is still open
     * counts up to now; a past day with no check-out counts as zero (unknown), and one day never counts for
     * more than {@link #MAX_DAY_MINUTES} so a forgotten check-out cannot dominate the ranking.
     */
    long officeMinutes(AttendanceSession s) {
        if (s.getWorkMode() != WorkMode.OFFICE || s.getCheckInAt() == null) {
            return 0;
        }
        Instant end = s.getCheckOutAt();
        if (end == null && s.getWorkDate().equals(clock.today())) {
            end = clock.now();
        }
        if (end == null || end.isBefore(s.getCheckInAt())) {
            return 0;
        }
        return Math.min(Duration.between(s.getCheckInAt(), end).toMinutes(), MAX_DAY_MINUTES);
    }

    private List<User> people() {
        return users.findByActiveTrueOrderByFullNameAsc().stream().filter(u -> !u.isPending()).toList();
    }

    private static LocalDate weekStart(LocalDate today) {
        return today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
    }

    @Transactional(readOnly = true)
    public Overview overview(Long userId) {
        LocalDate today = clock.today();
        YearMonth thisMonth = YearMonth.from(today);
        LocalDate earliest = thisMonth.atDay(1).minusMonths(HALL_OF_FAME_MONTHS);
        Days days = load(earliest, today);
        List<User> people = people();

        // "Your rank" is worked out from the full boards; only the lists that are shown are cut to the top 10.
        List<Entry> monthAll = entries(thisMonth.atDay(1), thisMonth.atEndOfMonth(), today, days, people, userId);
        Month current = new Month(thisMonth.toString(), decided(thisMonth.atDay(1), thisMonth.atEndOfMonth(), today),
                false, monthAll.stream().limit(LEADERBOARD_SIZE).toList());

        LocalDate weekStart = weekStart(today);
        LocalDate weekEnd = weekStart.plusDays(6);
        List<Entry> weekAll = entries(weekStart, weekEnd, today, days, people, userId);
        Week week = new Week(weekStart.toString(), weekEnd.toString(), decided(weekStart, weekEnd, today),
                weekAll.stream().limit(LEADERBOARD_SIZE).toList());

        List<Month> hall = new ArrayList<>();
        for (int i = 1; i <= HALL_OF_FAME_MONTHS; i++) {
            Month m = closedMonth(thisMonth.minusMonths(i), today, days, people, userId);
            if (!m.entries().isEmpty()) {
                hall.add(m);
            }
        }
        return new Overview(me(userId, today, monthAll, weekAll), week, current, hall);
    }

    /**
     * Posts last month's top streaks to the team feed and notifies the winners. Done at most once per month.
     * Returns the id of the new post.
     */
    @Transactional
    public Long celebrate(Long managerId) {
        LocalDate today = clock.today();
        YearMonth last = YearMonth.from(today).minusMonths(1);
        Month m = closedMonth(last, today, load(last.atDay(1), last.atEndOfMonth()), people(), managerId);
        List<Entry> winners = m.entries().stream().filter(e -> e.rank() == 1).toList();
        if (winners.isEmpty()) {
            throw ApiException.badRequest("Nobody has a streak to celebrate for " + label(last));
        }
        int days = winners.get(0).longestStreak();
        String text = "Streak champions for " + label(last) + ": "
                + String.join(", ", winners.stream().map(Entry::fullName).toList())
                + " with " + days + " day" + (days == 1 ? "" : "s") + " in a row in the office. Congratulations!";
        if (posts.existsByContent(text)) {
            throw ApiException.conflict("Already celebrated " + label(last));
        }
        Post post = social.createPost(managerId, text, null);
        winners.forEach(w -> notifications.notify(w.userId(), "STREAK_CHAMPION",
                "You had the longest streak in " + label(last) + ": " + days + " day" + (days == 1 ? "" : "s")
                        + " in a row. Well done!"));
        return post.getId();
    }

    /**
     * Restores the missed working days (for example sick leave) that sit before the person's streak, so the streak
     * carries on instead of starting again. Allowed once per calendar month, for at most
     * {@value StreakCalculator#RESTORE_MAX_DAYS} working days.
     */
    @Transactional
    public Restore restore(Long userId) {
        LocalDate today = clock.today();
        String month = YearMonth.from(today).toString();
        if (restores.existsByUserIdAndRestoreMonth(userId, month)) {
            throw ApiException.conflict("You have already restored a streak this month");
        }
        List<LocalDate> gap = StreakCalculator.restorableGap(cal, officeDays(userId, today), restoredDays(userId),
                today);
        if (gap.isEmpty()) {
            throw ApiException.badRequest("There is nothing to restore");
        }
        Instant now = clock.now();
        gap.forEach(d -> restores.save(new StreakRestore(userId, d, month, now)));
        return new Restore(false, true, List.of());
    }

    static String label(YearMonth ym) {
        return ym.getMonth().getDisplayName(TextStyle.FULL, Locale.ENGLISH) + " " + ym.getYear();
    }

    /**
     * Only an office day that was checked out counts. A planned day, a work-from-home day, a cancelled day or a day
     * still checked in (no check-out yet) does not.
     */
    private boolean counts(AttendanceSession s) {
        if (!cal.isWorkday(s.getWorkDate()) || s.getWorkMode() != WorkMode.OFFICE) {
            return false;
        }
        return s.getCheckInAt() != null && s.getCheckOutAt() != null && s.getStatus() == AttendanceStatus.COMPLETED;
    }

    /** All working days in the whole period (Monday to Friday minus holidays), not only the ones passed so far. */
    private int decided(LocalDate from, LocalDate periodEnd, LocalDate today) {
        return workingDays(from, periodEnd);
    }

    private int workingDays(LocalDate from, LocalDate to) {
        int n = 0;
        for (LocalDate d = from; !d.isAfter(to); d = d.plusDays(1)) {
            if (cal.isWorkday(d)) {
                n++;
            }
        }
        return n;
    }

    private Month closedMonth(YearMonth ym, LocalDate today, Days data, List<User> people, Long viewer) {
        LocalDate from = ym.atDay(1);
        LocalDate to = ym.atEndOfMonth();
        List<Entry> podium = entries(from, to, today, data, people, viewer).stream()
                .filter(e -> e.rank() <= PODIUM).toList();
        return new Month(ym.toString(), decided(from, to, today), true, podium);
    }

    /** Everyone with at least one shared office day in the period, ranked (the whole list, not cut). */
    private List<Entry> entries(LocalDate from, LocalDate periodEnd, LocalDate today, Days data, List<User> people,
                                Long viewer) {
        LocalDate to = periodEnd.isBefore(today) ? periodEnd : today;
        List<StreakCalculator.Score> scores = people.stream()
                .map(u -> {
                    Set<LocalDate> office = data.shared().getOrDefault(u.getId(), Set.of());
                    Set<LocalDate> restored = data.restored().getOrDefault(u.getId(), Set.of());
                    long minutes = data.sharedMinutes().getOrDefault(u.getId(), Map.of()).entrySet().stream()
                            .filter(e -> !e.getKey().isBefore(from) && !e.getKey().isAfter(to))
                            .mapToLong(Map.Entry::getValue).sum();
                    return new StreakCalculator.Score(u.getId(), u.getFullName(),
                            StreakCalculator.longestRun(cal, office, restored, from, to, today),
                            StreakCalculator.tally(cal, office, from, to, today).met(), minutes);
                })
                .filter(s -> s.daysMet() > 0)
                .sorted(StreakCalculator.RANKING)
                .toList();

        List<Entry> entries = new ArrayList<>();
        int rank = 0;
        StreakCalculator.Score prev = null;
        for (int i = 0; i < scores.size(); i++) {
            StreakCalculator.Score s = scores.get(i);
            if (prev == null || !StreakCalculator.tied(s, prev)) {
                rank = i + 1;
            }
            prev = s;
            boolean perfect = StreakCalculator
                    .tally(cal, data.shared().getOrDefault(s.userId(), Set.of()), from, to, today).perfect();
            entries.add(new Entry(rank, s.userId(), s.name(), s.longest(), s.daysMet(), perfect,
                    s.userId().equals(viewer)));
        }
        return entries;
    }

    private Me me(Long userId, LocalDate today, List<Entry> monthAll, List<Entry> weekAll) {
        Set<LocalDate> mine = officeDays(userId, today);
        Set<LocalDate> restored = restoredDays(userId);
        StreakCalculator.Current cur = StreakCalculator.current(cal, mine, restored, today);
        LocalDate monthStart = today.withDayOfMonth(1);
        int best = Math.max(StreakCalculator.longestRun(cal, mine, restored, BEGINNING, today, today), cur.length());
        StreakCalculator.Tally month = StreakCalculator.tally(cal, mine, monthStart, today, today);

        Integer nextMilestone = null;
        for (int m : MILESTONES) {
            if (m > cur.length()) {
                nextMilestone = m;
                break;
            }
        }
        Integer rank = monthAll.stream().filter(Entry::me).map(Entry::rank).findFirst().orElse(null);
        Integer weekRank = weekAll.stream().filter(Entry::me).map(Entry::rank).findFirst().orElse(null);

        // Months fully in the past in which the person was in the office on every working day.
        int perfectMonths = 0;
        if (!mine.isEmpty()) {
            YearMonth first = YearMonth.from(mine.stream().min(LocalDate::compareTo).orElse(today));
            for (YearMonth ym = first; ym.isBefore(YearMonth.from(today)); ym = ym.plusMonths(1)) {
                if (StreakCalculator.tally(cal, mine, ym.atDay(1), ym.atEndOfMonth(), today).perfect()) {
                    perfectMonths++;
                }
            }
        }

        List<Badge> badges = List.of(
                new Badge("TWO_WEEKS", "Two weeks strong", "10 working days in a row in the office", best >= TWO_WEEKS),
                new Badge("MONTHLY_CHAMPION", "Monthly champion",
                        "In the office on every working day of a month", perfectMonths > 0),
                new Badge("UNSTOPPABLE", "Unstoppable", "30 working days in a row in the office",
                        best >= UNSTOPPABLE));

        int monthDays = workingDays(monthStart, YearMonth.from(today).atEndOfMonth());
        return new Me(cur.length(), cur.todayDone(), cur.atRisk(),
                StreakCalculator.longestRun(cal, mine, restored, monthStart, today, today), month.met(), monthDays,
                best, rank, weekRank, nextMilestone, perfectMonths, badges, restoreInfo(userId, today, mine, restored));
    }

    private Restore restoreInfo(Long userId, LocalDate today, Set<LocalDate> mine, Set<LocalDate> restored) {
        boolean used = restores.existsByUserIdAndRestoreMonth(userId, YearMonth.from(today).toString());
        List<LocalDate> gap = used ? List.of() : StreakCalculator.restorableGap(cal, mine, restored, today);
        return new Restore(!gap.isEmpty(), used, gap.reversed());
    }
}
