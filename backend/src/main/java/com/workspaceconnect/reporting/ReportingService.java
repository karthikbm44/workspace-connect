package com.workspaceconnect.reporting;

import com.workspaceconnect.attendance.AttendanceRepository;
import com.workspaceconnect.attendance.AttendanceSession;
import com.workspaceconnect.attendance.AttendanceStatus;
import com.workspaceconnect.attendance.WorkMode;
import com.workspaceconnect.common.OfficeClock;
import com.workspaceconnect.common.exception.ApiException;
import com.workspaceconnect.social.comment.CommentRepository;
import com.workspaceconnect.social.post.PostRepository;
import com.workspaceconnect.social.reaction.ReactionRepository;
import com.workspaceconnect.user.User;
import com.workspaceconnect.user.UserRepository;
import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.TemporalAdjusters;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Manager/admin reporting. Selected work mode, check-ins and office-network verification are reported
 * separately. A network match shows the check-in came from the office network; it is not proof of
 * physical presence and must not be used as an automatic performance score.
 */
@Service
public class ReportingService {

    private static final int TREND_WEEKS = 4;

    /** One employee's check-in on a day. {@code onOfficeNetwork} is null when verification is not configured. */
    public record CheckInEntry(String fullName, Instant checkInAt, Instant checkOutAt, Boolean onOfficeNetwork) {
    }

    public record DayStat(LocalDate date, long office, long wfh, long officeCheckIns, long networkVerified,
                          List<CheckInEntry> checkIns) {
    }

    public record WeekTrend(LocalDate weekStart, long officeSelections, long wfhSelections, long posts,
                            long comments, long reactions) {
    }

    public record WeeklyReport(LocalDate weekStart, LocalDate weekEnd, long activeMembers, List<DayStat> days,
                               long officeCheckInSessions, long networkVerifiedCheckIns,
                               long posts, long comments, long reactions, List<WeekTrend> trend) {
    }

    private final AttendanceRepository attendance;
    private final PostRepository posts;
    private final CommentRepository comments;
    private final ReactionRepository reactions;
    private final UserRepository users;
    private final OfficeClock clock;

    public ReportingService(AttendanceRepository attendance, PostRepository posts, CommentRepository comments,
                            ReactionRepository reactions, UserRepository users, OfficeClock clock) {
        this.attendance = attendance;
        this.posts = posts;
        this.comments = comments;
        this.reactions = reactions;
        this.users = users;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public WeeklyReport weekly(LocalDate anyDayInWeek) {
        LocalDate day = anyDayInWeek == null ? clock.today() : anyDayInWeek;
        if (day.isAfter(clock.today().plusDays(30)) || day.isBefore(clock.today().minusYears(5))) {
            throw ApiException.badRequest("Date out of range");
        }
        LocalDate start = day.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
        LocalDate end = start.plusDays(6);

        List<AttendanceSession> sessions = attendance.findByWorkDateBetween(start, end).stream()
                .filter(s -> s.getStatus() != AttendanceStatus.CANCELLED).toList();
        Map<Long, User> names = users.findAllById(sessions.stream().map(AttendanceSession::getUserId).distinct()
                .toList()).stream().collect(Collectors.toMap(User::getId, Function.identity()));

        List<DayStat> days = new ArrayList<>();
        for (int i = 0; i < 7; i++) {
            LocalDate d = start.plusDays(i);
            List<AttendanceSession> today = sessions.stream().filter(s -> s.getWorkDate().equals(d)).toList();
            long office = today.stream().filter(s -> s.getWorkMode() == WorkMode.OFFICE).count();
            long wfh = today.stream().filter(s -> s.getWorkMode() == WorkMode.WFH).count();
            List<CheckInEntry> entries = today.stream()
                    .filter(s -> s.getWorkMode() == WorkMode.OFFICE && s.getCheckInAt() != null)
                    .map(s -> new CheckInEntry(
                            names.containsKey(s.getUserId()) ? names.get(s.getUserId()).getFullName() : "Unknown",
                            s.getCheckInAt(), s.getCheckOutAt(), s.getOnOfficeNetwork()))
                    .sorted(Comparator.comparing(CheckInEntry::fullName, String.CASE_INSENSITIVE_ORDER))
                    .toList();
            long verified = entries.stream().filter(e -> Boolean.TRUE.equals(e.onOfficeNetwork())).count();
            days.add(new DayStat(d, office, wfh, entries.size(), verified, entries));
        }

        Instant from = clock.startOfDay(start);
        Instant to = clock.startOfDay(end.plusDays(1));

        List<WeekTrend> trend = new ArrayList<>();
        for (int w = TREND_WEEKS - 1; w >= 0; w--) {
            trend.add(trendFor(start.minusWeeks(w)));
        }

        return new WeeklyReport(start, end, users.countByActiveTrue(), days,
                attendance.countOfficeCheckIns(start, end), attendance.countNetworkVerifiedCheckIns(start, end),
                posts.countBetween(from, to), comments.countBetween(from, to), reactions.countBetween(from, to),
                trend);
    }

    private WeekTrend trendFor(LocalDate weekStart) {
        LocalDate weekEnd = weekStart.plusDays(6);
        List<AttendanceSession> sessions = attendance.findByWorkDateBetween(weekStart, weekEnd);
        long office = sessions.stream().filter(s -> s.getWorkMode() == WorkMode.OFFICE).count();
        long wfh = sessions.stream().filter(s -> s.getWorkMode() == WorkMode.WFH).count();
        Instant from = clock.startOfDay(weekStart);
        Instant to = clock.startOfDay(weekEnd.plusDays(1));
        return new WeekTrend(weekStart, office, wfh, posts.countBetween(from, to), comments.countBetween(from, to),
                reactions.countBetween(from, to));
    }

    public String toCsv(WeeklyReport r) {
        StringBuilder sb = new StringBuilder();
        sb.append("date,office_selected,wfh_selected,office_check_ins,office_network_verified\n");
        for (DayStat d : r.days()) {
            sb.append(d.date()).append(',').append(d.office()).append(',').append(d.wfh()).append(',')
                    .append(d.officeCheckIns()).append(',').append(d.networkVerified()).append('\n');
        }
        sb.append('\n').append("metric,value\n");
        sb.append("week_start,").append(r.weekStart()).append('\n');
        sb.append("active_members,").append(r.activeMembers()).append('\n');
        sb.append("office_check_in_sessions,").append(r.officeCheckInSessions()).append('\n');
        sb.append("office_network_verified_check_ins,").append(r.networkVerifiedCheckIns()).append('\n');
        sb.append("posts,").append(r.posts()).append('\n');
        sb.append("comments,").append(r.comments()).append('\n');
        sb.append("reactions,").append(r.reactions()).append('\n');
        return sb.toString();
    }
}
