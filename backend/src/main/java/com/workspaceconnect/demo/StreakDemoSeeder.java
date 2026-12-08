package com.workspaceconnect.demo;

import com.workspaceconnect.attendance.AttendanceRepository;
import com.workspaceconnect.attendance.AttendanceSession;
import com.workspaceconnect.attendance.AttendanceStatus;
import com.workspaceconnect.attendance.WorkMode;
import com.workspaceconnect.common.OfficeClock;
import com.workspaceconnect.streak.WorkCalendar;
import com.workspaceconnect.user.User;
import com.workspaceconnect.user.UserRepository;
import java.time.Instant;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.temporal.ChronoUnit;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Showcase data for the streaks feature. Runs only with {@code app.demo.enabled=true} AND
 * {@code app.demo.streaks=true} (env DEMO_DATA=true and DEMO_STREAKS=true).
 *
 * <p>For the demo staff it rewrites attendance from the start of the month three months ago up to the last working
 * day before today, so the leaderboard, the hall of fame and each person's streak tell a clear story. Each person has
 * a run of office days ending at the last working day, a miss before it, and occasional misses further back. The
 * result is deterministic and relative to today, so running it again produces the same picture. Today and accounts
 * that are not demo staff are never touched.
 */
@Component
@Order(110)
@ConditionalOnProperty(name = {"app.demo.enabled", "app.demo.streaks"}, havingValue = "true")
public class StreakDemoSeeder implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(StreakDemoSeeder.class);
    private static final String DOMAIN = "@workspace.local";
    private static final int MONTHS_BACK = 3;
    private static final int FOREVER = Integer.MAX_VALUE;

    /**
     * @param email    demo account (without the domain)
     * @param recent   office working days in a row ending at the last working day (the "current streak"); the day
     *                 before that run is a miss
     * @param period   further back, a working day is missed when (daysBack + seed) % period == 0, giving each person
     *                 a different rhythm
     * @param seed     offsets the rhythm so people do not all miss the same day
     * @param shared   whether the person shares their status with teammates (and so appears on the leaderboard)
     */
    private record Profile(String email, int recent, int period, int seed, boolean shared) {
    }

    private static final List<Profile> PROFILES = List.of(
            new Profile("priya.sharma", FOREVER, 1, 0, true),
            new Profile("ananya.iyer", 6, 14, 1, true),
            new Profile("divya.menon", 8, 16, 4, true),
            new Profile("sanjay.rao", 3, 9, 3, true),
            new Profile("arjun.nair", 12, 18, 5, false),
            new Profile("meera.joshi", 5, 11, 2, true),
            new Profile("rahul.verma", 2, 8, 0, true),
            new Profile("vikram.singh", 0, 5, 2, true),
            new Profile("neha.kapoor", 1, 13, 7, true),
            new Profile("demo.employee", 4, 12, 3, true));

    private final UserRepository users;
    private final AttendanceRepository attendance;
    private final OfficeClock clock;
    private final WorkCalendar cal;
    private final TransactionTemplate tx;

    public StreakDemoSeeder(UserRepository users, AttendanceRepository attendance, OfficeClock clock,
                            WorkCalendar cal, PlatformTransactionManager txManager) {
        this.users = users;
        this.attendance = attendance;
        this.clock = clock;
        this.cal = cal;
        this.tx = new TransactionTemplate(txManager);
    }

    @Override
    public void run(ApplicationArguments args) {
        tx.executeWithoutResult(status -> seed());
    }

    private void seed() {
        LocalDate today = clock.today();
        LocalDate lastWorkday = cal.previousWorkday(today);
        LocalDate from = YearMonth.from(today).minusMonths(MONTHS_BACK).atDay(1);
        int seeded = 0;
        for (Profile p : PROFILES) {
            User u = users.findByEmailIgnoreCase(p.email() + DOMAIN).orElse(null);
            if (u == null) {
                continue;
            }
            attendance.deleteAll(attendance.findByUserIdAndWorkDateBetweenOrderByWorkDateAsc(u.getId(), from,
                    today.minusDays(1)));
            attendance.flush();
            int back = 0; // working days back from the last working day (0 = the last working day)
            for (LocalDate d = lastWorkday; !d.isBefore(from); d = d.minusDays(1)) {
                if (!cal.isWorkday(d)) {
                    continue;
                }
                if (inOffice(p, back)) {
                    attendance.save(session(u.getId(), p, d));
                    seeded++;
                } else {
                    // Missed days are spent at home, so the data still looks like a hybrid team.
                    attendance.save(homeSession(u.getId(), p, d));
                }
                back++;
            }
        }
        log.info("Streak demo data ready ({} office days)", seeded);
    }

    /** Whether the person is in the office {@code back} working days before the last working day. */
    private boolean inOffice(Profile p, int back) {
        if (p.recent() == FOREVER || back < p.recent()) {
            return true;
        }
        if (back == p.recent()) {
            return false; // the miss that ended the earlier run
        }
        return (back + p.seed()) % p.period() != 0;
    }

    private AttendanceSession session(Long userId, Profile p, LocalDate d) {
        AttendanceSession s = new AttendanceSession(userId, d, WorkMode.OFFICE, p.shared(), at(d, 8, 0));
        // Hours differ per person and per day (about 7 to 9 hours) so equal streaks still rank differently.
        Instant in = at(d, 9, (d.getDayOfMonth() * 3 + p.seed() * 5) % 40);
        long workedMinutes = 420 + (d.getDayOfMonth() * 11 + p.seed() * 37) % 120;
        s.setCheckInAt(in);
        s.setCheckOutAt(in.plus(workedMinutes, ChronoUnit.MINUTES));
        s.setOnOfficeNetwork(true);
        s.setStatus(AttendanceStatus.COMPLETED);
        return s;
    }

    private AttendanceSession homeSession(Long userId, Profile p, LocalDate d) {
        return new AttendanceSession(userId, d, WorkMode.WFH, p.shared(), at(d, 8, 0));
    }

    private Instant at(LocalDate date, int hour, int minute) {
        return date.atTime(hour, minute).atZone(clock.zone()).toInstant().truncatedTo(ChronoUnit.SECONDS);
    }
}
