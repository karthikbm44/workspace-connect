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
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.format.TextStyle;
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
 * Streaks are derived from attendance records, so no extra data is stored.
 *
 * <p>A streak is a run of consecutive working days (Monday to Friday) with an office check-in. Weekends are skipped.
 * The leaderboard only uses days the person chose to share with teammates. Streaks are for fun and recognition; they
 * are not a performance measure.
 */
@Service
public class StreakService {

    static final int HALL_OF_FAME_MONTHS = 3;
    static final long MAX_DAY_MINUTES = 16 * 60;
    static final int PODIUM = 3;
    static final int LEADERBOARD_SIZE = 10;
    static final int[] MILESTONES = {3, 7, 14, 30};

    public record Badge(String code, String label, String description, boolean earned) {
    }

    /** {@code daysMet} counts office days; {@code perfect} means every decided working day was one. */
    public record Entry(int rank, Long userId, String fullName, int longestStreak, int daysMet, boolean perfect,
                        boolean me) {
    }

    /** {@code days} is the number of working days of the month that have been decided. */
    public record Month(String month, int days, boolean closed, List<Entry> entries) {
    }

    public record Me(int currentStreak, boolean todayDone, boolean atRisk, int longestThisMonth,
                     int daysMetThisMonth, int daysThisMonth, int bestStreak, Integer rank, Integer nextMilestone,
                     int championMonths, List<Badge> badges) {
    }

    public record Overview(Me me, Month current, List<Month> hallOfFame) {
    }

    private final AttendanceRepository attendance;
    private final UserRepository users;
    private final PostRepository posts;
    private final SocialService social;
    private final NotificationService notifications;
    private final OfficeClock clock;

    public StreakService(AttendanceRepository attendance, UserRepository users, PostRepository posts,
                         SocialService social, NotificationService notifications, OfficeClock clock) {
        this.attendance = attendance;
        this.users = users;
        this.posts = posts;
        this.social = social;
        this.notifications = notifications;
        this.clock = clock;
    }

    /**
     * Office days per person: {@code all} for the person's own view, {@code shared} for the leaderboard.
     * {@code sharedMinutes} is the time spent in the office on each shared day; it only breaks ranking ties.
     */
    private record Days(Map<Long, Set<LocalDate>> all, Map<Long, Set<LocalDate>> shared,
                        Map<Long, Map<LocalDate, Long>> sharedMinutes) {
    }

    private Days load(LocalDate earliest, LocalDate latest) {
        Map<Long, Set<LocalDate>> all = new HashMap<>();
        Map<Long, Set<LocalDate>> shared = new HashMap<>();
        Map<Long, Map<LocalDate, Long>> minutes = new HashMap<>();
        for (AttendanceSession s : attendance.findByWorkDateBetween(earliest, latest)) {
            if (!counts(s)) {
                continue;
            }
            all.computeIfAbsent(s.getUserId(), k -> new HashSet<>()).add(s.getWorkDate());
            if (s.isShared()) {
                shared.computeIfAbsent(s.getUserId(), k -> new HashSet<>()).add(s.getWorkDate());
                minutes.computeIfAbsent(s.getUserId(), k -> new HashMap<>()).put(s.getWorkDate(), officeMinutes(s));
            }
        }
        return new Days(all, shared, minutes);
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

    private LocalDate earliest(YearMonth thisMonth) {
        return thisMonth.atDay(1).minusMonths(HALL_OF_FAME_MONTHS);
    }

    @Transactional(readOnly = true)
    public Overview overview(Long userId) {
        LocalDate today = clock.today();
        YearMonth thisMonth = YearMonth.from(today);
        LocalDate earliest = earliest(thisMonth);
        Days days = load(earliest, today);
        Map<Long, Set<LocalDate>> all = days.all();
        List<User> people = people();

        Month current = board(thisMonth, today, days, people, userId, false);
        List<Month> hall = new ArrayList<>();
        for (int i = 1; i <= HALL_OF_FAME_MONTHS; i++) {
            Month m = board(thisMonth.minusMonths(i), today, days, people, userId, true);
            if (!m.entries().isEmpty()) {
                hall.add(m);
            }
        }
        // "Your rank" is worked out from the full board; only the list that is shown is cut to the top 10.
        Me me = me(userId, today, earliest, all, current, hall);
        Month shown = new Month(current.month(), current.days(), current.closed(),
                current.entries().stream().limit(LEADERBOARD_SIZE).toList());
        return new Overview(me, shown, hall);
    }

    /**
     * Posts last month's top streaks to the team feed and notifies the winners. Done at most once per month.
     * Returns the id of the new post.
     */
    @Transactional
    public Long celebrate(Long managerId) {
        YearMonth last = YearMonth.from(clock.today()).minusMonths(1);
        LocalDate today = clock.today();
        Month m = board(last, today, load(last.atDay(1), last.atEndOfMonth()), people(), managerId, true);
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

    static String label(YearMonth ym) {
        return ym.getMonth().getDisplayName(TextStyle.FULL, Locale.ENGLISH) + " " + ym.getYear();
    }

    /** Only an office check-in counts. A planned day, a work-from-home day or a cancelled day does not. */
    private boolean counts(AttendanceSession s) {
        if (!StreakCalculator.isWorkday(s.getWorkDate()) || s.getStatus() == AttendanceStatus.CANCELLED
                || s.getWorkMode() != WorkMode.OFFICE) {
            return false;
        }
        return s.getCheckInAt() != null
                && (s.getStatus() == AttendanceStatus.CHECKED_IN || s.getStatus() == AttendanceStatus.COMPLETED);
    }

    private Month board(YearMonth ym, LocalDate today, Days data, List<User> people, Long viewer, boolean closed) {
        LocalDate from = ym.atDay(1);
        LocalDate to = closed || ym.atEndOfMonth().isBefore(today) ? ym.atEndOfMonth() : today;
        // Today counts as a working day here, so someone already in the office never has more days than the total.
        int decided = StreakCalculator.tally(Set.of(today), from, to, today).days();

        List<StreakCalculator.Score> scores = people.stream()
                .map(u -> {
                    Set<LocalDate> office = data.shared().getOrDefault(u.getId(), Set.of());
                    long minutes = data.sharedMinutes().getOrDefault(u.getId(), Map.of()).entrySet().stream()
                            .filter(e -> !e.getKey().isBefore(from) && !e.getKey().isAfter(to))
                            .mapToLong(Map.Entry::getValue).sum();
                    return new StreakCalculator.Score(u.getId(), u.getFullName(),
                            StreakCalculator.longestRun(office, from, to, today),
                            StreakCalculator.tally(office, from, to, today).met(), minutes);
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
                    .tally(data.shared().getOrDefault(s.userId(), Set.of()), from, to, today).perfect();
            entries.add(new Entry(rank, s.userId(), s.name(), s.longest(), s.daysMet(), perfect,
                    s.userId().equals(viewer)));
        }
        if (closed) {
            entries = entries.stream().filter(e -> e.rank() <= PODIUM).toList();
        }
        return new Month(ym.toString(), decided, closed, entries);
    }

    private Me me(Long userId, LocalDate today, LocalDate earliest, Map<Long, Set<LocalDate>> all, Month current,
                  List<Month> hall) {
        Set<LocalDate> mine = all.getOrDefault(userId, Set.of());
        StreakCalculator.Current cur = StreakCalculator.current(mine, today, earliest);
        LocalDate monthStart = today.withDayOfMonth(1);
        int best = Math.max(StreakCalculator.longestRun(mine, earliest, today, today), cur.length());
        StreakCalculator.Tally month = StreakCalculator.tally(mine, monthStart, today, today);

        Integer nextMilestone = null;
        for (int m : MILESTONES) {
            if (m > cur.length()) {
                nextMilestone = m;
                break;
            }
        }
        Integer rank = current.entries().stream().filter(Entry::me).map(Entry::rank).findFirst().orElse(null);
        int championMonths = (int) hall.stream()
                .filter(m -> m.entries().stream().anyMatch(e -> e.me() && e.rank() == 1)).count();

        boolean perfectMonth = false;
        for (int i = 1; i <= HALL_OF_FAME_MONTHS; i++) {
            YearMonth ym = YearMonth.from(today).minusMonths(i);
            if (StreakCalculator.tally(mine, ym.atDay(1), ym.atEndOfMonth(), today).perfect()) {
                perfectMonth = true;
            }
        }

        List<Badge> badges = new ArrayList<>();
        badges.add(new Badge("STREAK_3", "Getting going", "3 days in a row in the office", best >= 3));
        badges.add(new Badge("STREAK_7", "A full week and more", "7 days in a row in the office", best >= 7));
        badges.add(new Badge("STREAK_14", "Steady rhythm", "14 days in a row in the office", best >= 14));
        badges.add(new Badge("STREAK_30", "Unstoppable", "30 days in a row in the office", best >= 30));
        badges.add(new Badge("PERFECT_MONTH", "Every day", "In the office on every working day of a month",
                perfectMonth));
        badges.add(new Badge("CHAMPION", "Monthly champion", "Longest streak of a month", championMonths > 0));

        int monthDays = StreakCalculator.tally(Set.of(today), monthStart, today, today).days();
        return new Me(cur.length(), cur.todayDone(), cur.atRisk(),
                StreakCalculator.longestRun(mine, monthStart, today, today), month.met(), monthDays,
                best, rank, nextMilestone, championMonths, badges);
    }
}
