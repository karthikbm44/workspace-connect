package com.workspaceconnect.streak;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.workspaceconnect.attendance.AttendanceRepository;
import com.workspaceconnect.attendance.AttendanceSession;
import com.workspaceconnect.attendance.AttendanceStatus;
import com.workspaceconnect.attendance.WorkMode;
import com.workspaceconnect.common.OfficeClock;
import com.workspaceconnect.security.JwtCookieFilter;
import com.workspaceconnect.user.Role;
import com.workspaceconnect.user.UserService;
import jakarta.servlet.http.Cookie;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:wscstreak;MODE=PostgreSQL;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1",
        "app.office-timezone=UTC"
})
@AutoConfigureMockMvc
class StreakIntegrationTest {

    private static final String PASSWORD = "correct-horse-battery";
    private static final AtomicInteger SEQ = new AtomicInteger();

    @TempDir
    static Path imageDir;

    @DynamicPropertySource
    static void props(DynamicPropertyRegistry r) {
        r.add("app.storage.directory", () -> imageDir.toString());
    }

    @Autowired
    MockMvc mvc;
    @Autowired
    UserService users;
    @Autowired
    AttendanceRepository attendance;
    @Autowired
    OfficeClock clock;
    @Autowired
    StreakService streaks;
    @Autowired
    WorkCalendar cal;
    @Autowired
    ObjectMapper json;

    private record Account(Long id, String name, Cookie cookie) {
    }

    private Account account(Role role) throws Exception {
        String email = role.name().toLowerCase() + SEQ.incrementAndGet() + "@example.com";
        String name = "Person " + email.substring(0, email.indexOf('@'));
        Long id = users.create(name, email, PASSWORD, role).getId();
        MvcResult res = mvc.perform(post("/api/auth/login").with(csrf()).contentType(MediaType.APPLICATION_JSON)
                .content("{\"email\":\"" + email + "\",\"password\":\"" + PASSWORD + "\"}"))
                .andExpect(status().isOk()).andReturn();
        return new Account(id, name, res.getResponse().getCookie(JwtCookieFilter.COOKIE_NAME));
    }

    private JsonNode overview(Account a) throws Exception {
        MvcResult r = mvc.perform(get("/api/streaks/overview").cookie(a.cookie())).andExpect(status().isOk())
                .andReturn();
        return json.readTree(r.getResponse().getContentAsString());
    }

    /** One completed office day (checked in and checked out). */
    private void attend(Account a, LocalDate day, boolean shared) {
        AttendanceSession s = new AttendanceSession(a.id(), day, WorkMode.OFFICE, shared,
                day.atTime(8, 0).atZone(clock.zone()).toInstant());
        s.setCheckInAt(day.atTime(9, 0).atZone(clock.zone()).toInstant());
        s.setCheckOutAt(day.atTime(17, 0).atZone(clock.zone()).toInstant());
        s.setStatus(AttendanceStatus.COMPLETED);
        attendance.save(s);
    }

    /** In the office on each of the last {@code count} working days before today. */
    private void attendLastWorkdays(Account a, int count, boolean shared) {
        LocalDate d = clock.today();
        for (int i = 0; i < count; i++) {
            d = cal.previousWorkday(d);
            attend(a, d, shared);
        }
    }

    /** In the office on every working day of the month. */
    private void attendMonth(Account a, YearMonth ym, boolean shared) {
        for (LocalDate d = ym.atDay(1); !d.isAfter(ym.atEndOfMonth()); d = d.plusDays(1)) {
            if (cal.isWorkday(d)) {
                attend(a, d, shared);
            }
        }
    }

    /** A completed office day with the given minutes in the office. */
    private void attendHours(Account a, LocalDate day, int minutes) {
        AttendanceSession s = new AttendanceSession(a.id(), day, WorkMode.OFFICE, true,
                day.atTime(8, 0).atZone(clock.zone()).toInstant());
        var in = day.atTime(9, 0).atZone(clock.zone()).toInstant();
        s.setCheckInAt(in);
        s.setCheckOutAt(in.plusSeconds(minutes * 60L));
        s.setStatus(AttendanceStatus.COMPLETED);
        attendance.save(s);
    }

    @Test
    void equalStreaksAreRankedByTimeInTheOfficeWithoutExposingTheHours() throws Exception {
        Account longer = account(Role.EMPLOYEE);
        Account shorter = account(Role.EMPLOYEE);
        // Two months back: no other test in this class uses that month.
        YearMonth ym = YearMonth.from(clock.today()).minusMonths(2);
        for (LocalDate d = ym.atDay(1); !d.isAfter(ym.atEndOfMonth()); d = d.plusDays(1)) {
            if (cal.isWorkday(d)) {
                attendHours(shorter, d, 420);
                attendHours(longer, d, 540);
            }
        }
        JsonNode month = null;
        for (JsonNode m : overview(shorter).get("hallOfFame")) {
            if (m.get("month").asText().equals(ym.toString())) {
                month = m;
            }
        }
        assertThat(month).isNotNull();
        JsonNode entries = month.get("entries");
        assertThat(entries.get(0).get("fullName").asText()).isEqualTo(longer.name());
        assertThat(entries.get(0).get("rank").asInt()).isEqualTo(1);
        assertThat(entries.get(1).get("fullName").asText()).isEqualTo(shorter.name());
        assertThat(entries.get(1).get("rank").asInt()).isEqualTo(2);
        assertThat(entries.get(0).get("longestStreak").asInt()).isEqualTo(entries.get(1).get("longestStreak").asInt());
        // The hours are business logic only and never leave the server.
        assertThat(entries.get(0).toString()).doesNotContain("hour").doesNotContain("minute");
    }

    @Test
    void officeTimeIgnoresHomeDaysOpenPastDaysAndForgottenCheckOuts() {
        LocalDate day = clock.today().minusDays(10);
        var in = day.atTime(9, 0).atZone(clock.zone()).toInstant();

        AttendanceSession home = new AttendanceSession(1L, day, WorkMode.WFH, true, in);
        assertThat(streaks.officeMinutes(home)).isZero();

        AttendanceSession open = new AttendanceSession(1L, day, WorkMode.OFFICE, true, in);
        open.setCheckInAt(in);
        assertThat(streaks.officeMinutes(open)).isZero(); // past day, never checked out: unknown

        AttendanceSession forgotten = new AttendanceSession(1L, day, WorkMode.OFFICE, true, in);
        forgotten.setCheckInAt(in);
        forgotten.setCheckOutAt(in.plusSeconds(40 * 3600L));
        assertThat(streaks.officeMinutes(forgotten)).isEqualTo(StreakService.MAX_DAY_MINUTES);

        AttendanceSession normal = new AttendanceSession(1L, day, WorkMode.OFFICE, true, in);
        normal.setCheckInAt(in);
        normal.setCheckOutAt(in.plusSeconds(8 * 3600L));
        assertThat(streaks.officeMinutes(normal)).isEqualTo(480);
    }

    @Test
    void overviewRequiresLogin() throws Exception {
        mvc.perform(get("/api/streaks/overview")).andExpect(status().isUnauthorized());
    }

    private boolean earned(JsonNode me, String code) {
        for (JsonNode b : me.get("badges")) {
            if (b.get("code").asText().equals(code)) {
                return b.get("earned").asBoolean();
            }
        }
        return false;
    }

    @Test
    void aStreakIsConsecutiveWorkingDaysAndThereAreOnlyThreeBadges() throws Exception {
        Account a = account(Role.EMPLOYEE);
        attendLastWorkdays(a, 3, true);
        JsonNode me = overview(a).get("me");
        assertThat(me.get("badges")).hasSize(3);
        assertThat(me.get("bestStreak").asInt()).isGreaterThanOrEqualTo(3);
        assertThat(earned(me, "TWO_WEEKS")).isFalse();
        assertThat(earned(me, "UNSTOPPABLE")).isFalse();
        // Nothing logged today yet: the three days stand and the streak is at risk until today is checked in.
        assertThat(me.get("todayDone").asBoolean()).isFalse();
        if (cal.isWorkday(clock.today())) {
            assertThat(me.get("atRisk").asBoolean()).isTrue();
        }
        assertThat(me.get("currentStreak").asInt()).isEqualTo(3);
    }

    @Test
    void tenWorkingDaysInARowEarnTheTwoWeeksBadge() throws Exception {
        Account a = account(Role.EMPLOYEE);
        attendLastWorkdays(a, StreakService.TWO_WEEKS, true);
        JsonNode me = overview(a).get("me");
        assertThat(earned(me, "TWO_WEEKS")).isTrue();
        assertThat(earned(me, "UNSTOPPABLE")).isFalse();
    }

    @Test
    void aStreakKeepsGrowingPastAMonthWithNoCap() throws Exception {
        Account a = account(Role.EMPLOYEE);
        attendLastWorkdays(a, 70, true);
        JsonNode me = overview(a).get("me");
        assertThat(me.get("currentStreak").asInt()).isEqualTo(70);
        assertThat(earned(me, "UNSTOPPABLE")).isTrue();
    }

    @Test
    void theOverviewHasAWeeklyAndAMonthlyLeaderboardOfAtMostTen() throws Exception {
        Account a = account(Role.EMPLOYEE);
        attendLastWorkdays(a, 3, true);
        JsonNode o = overview(a);
        assertThat(o.get("week").get("entries").size()).isLessThanOrEqualTo(StreakService.LEADERBOARD_SIZE);
        assertThat(o.get("current").get("entries").size()).isLessThanOrEqualTo(StreakService.LEADERBOARD_SIZE);
        assertThat(o.get("week").get("start").asText()).isNotEmpty();
    }

    @Test
    void aMissedDayCanBeRestoredOnlyOncePerMonth() throws Exception {
        Account a = account(Role.EMPLOYEE);
        // Office days, then one missed working day (sick), then office days up to the last working day.
        LocalDate d = cal.previousWorkday(clock.today());
        attend(a, d, true);
        LocalDate missed = cal.previousWorkday(d);
        LocalDate before = cal.previousWorkday(missed);
        attend(a, before, true);
        attend(a, cal.previousWorkday(before), true);

        JsonNode me = overview(a).get("me");
        assertThat(me.get("currentStreak").asInt()).isEqualTo(1);
        assertThat(me.get("restore").get("available").asBoolean()).isTrue();
        assertThat(me.get("restore").get("days").get(0).asText()).isEqualTo(missed.toString());

        mvc.perform(post("/api/streaks/restore").with(csrf()).cookie(a.cookie())).andExpect(status().isOk());

        JsonNode after = overview(a).get("me");
        assertThat(after.get("currentStreak").asInt()).isEqualTo(3);
        assertThat(after.get("restore").get("usedThisMonth").asBoolean()).isTrue();
        assertThat(after.get("restore").get("available").asBoolean()).isFalse();

        // A second restore in the same month is refused.
        mvc.perform(post("/api/streaks/restore").with(csrf()).cookie(a.cookie())).andExpect(status().isConflict());
    }

    @Test
    void restoringWithNothingMissedIsRefused() throws Exception {
        Account a = account(Role.EMPLOYEE);
        mvc.perform(post("/api/streaks/restore").with(csrf()).cookie(a.cookie())).andExpect(status().isBadRequest());
    }

    @Test
    void officeDaysNeverExceedTheWorkingDaysShownForTheMonthEvenWhenTodayIsCheckedIn() throws Exception {
        Account a = account(Role.EMPLOYEE);
        LocalDate today = clock.today();
        YearMonth ym = YearMonth.from(today);
        for (LocalDate d = ym.atDay(1); !d.isAfter(today); d = d.plusDays(1)) {
            if (cal.isWorkday(d)) {
                attend(a, d, true);
            }
        }
        JsonNode current = overview(a).get("current");
        for (JsonNode e : current.get("entries")) {
            assertThat(e.get("daysMet").asInt()).isLessThanOrEqualTo(current.get("days").asInt());
        }
        JsonNode me = overview(a).get("me");
        assertThat(me.get("daysMetThisMonth").asInt()).isLessThanOrEqualTo(me.get("daysThisMonth").asInt());
    }

    @Test
    void plannedAndHomeDaysDoNotCountTowardAStreak() throws Exception {
        Account a = account(Role.EMPLOYEE);
        LocalDate d = clock.today();
        for (int i = 0; i < 2; i++) {
            d = cal.previousWorkday(d);
            // Planned for the office but never checked in.
            attendance.save(new AttendanceSession(a.id(), d, WorkMode.OFFICE, true, clock.now()));
        }
        for (int i = 0; i < 2; i++) {
            d = cal.previousWorkday(d);
            // Working from home, logged on the day.
            attendance.save(new AttendanceSession(a.id(), d, WorkMode.WFH, true,
                    d.atTime(8, 0).atZone(clock.zone()).toInstant()));
        }
        JsonNode me = overview(a).get("me");
        assertThat(me.get("currentStreak").asInt()).isZero();
        assertThat(me.get("bestStreak").asInt()).isZero();
    }

    @Test
    void aDayCheckedInButNeverCheckedOutDoesNotCount() throws Exception {
        Account a = account(Role.EMPLOYEE);
        LocalDate d = cal.previousWorkday(clock.today());
        AttendanceSession s = new AttendanceSession(a.id(), d, WorkMode.OFFICE, true,
                d.atTime(8, 0).atZone(clock.zone()).toInstant());
        s.setCheckInAt(d.atTime(9, 0).atZone(clock.zone()).toInstant());
        s.setStatus(AttendanceStatus.CHECKED_IN);
        attendance.save(s);
        JsonNode me = overview(a).get("me");
        assertThat(me.get("currentStreak").asInt()).isZero();
        assertThat(me.get("bestStreak").asInt()).isZero();
    }

    @Test
    void leaderboardOnlyShowsDaysPeopleChoseToShareButMyOwnStreakIncludesThem() throws Exception {
        Account shared = account(Role.EMPLOYEE);
        Account hidden = account(Role.EMPLOYEE);
        // Three months back is a closed month in the hall of fame that no other test in this class uses.
        YearMonth ym = YearMonth.from(clock.today()).minusMonths(3);
        attendMonth(shared, ym, true);
        attendMonth(hidden, ym, false);

        boolean sharedListed = false;
        boolean hiddenListed = false;
        for (JsonNode m : overview(shared).get("hallOfFame")) {
            if (m.get("month").asText().equals(ym.toString())) {
                for (JsonNode e : m.get("entries")) {
                    sharedListed |= e.get("userId").asLong() == shared.id();
                    hiddenListed |= e.get("userId").asLong() == hidden.id();
                }
            }
        }
        assertThat(sharedListed).isTrue();
        assertThat(hiddenListed).isFalse();
        assertThat(overview(hidden).get("me").get("bestStreak").asInt()).isGreaterThanOrEqualTo(3);
    }

    @Test
    void celebrateIsManagerOnlyAndPostsOnceToTheFeed() throws Exception {
        Account employee = account(Role.EMPLOYEE);
        Account manager = account(Role.MANAGER);
        Account winner = account(Role.EMPLOYEE);

        // A full previous month for the winner, shared with the team.
        YearMonth last = YearMonth.from(clock.today()).minusMonths(1);
        for (LocalDate d = last.atDay(1); !d.isAfter(last.atEndOfMonth()); d = d.plusDays(1)) {
            if (cal.isWorkday(d)) {
                attend(winner, d, true);
            }
        }

        mvc.perform(post("/api/streaks/celebrate").with(csrf()).cookie(employee.cookie()))
                .andExpect(status().isForbidden());

        JsonNode hall = overview(manager).get("hallOfFame");
        assertThat(hall.size()).isGreaterThan(0);
        assertThat(hall.get(0).get("entries").get(0).get("fullName").asText()).isEqualTo(winner.name());

        mvc.perform(post("/api/streaks/celebrate").with(csrf()).cookie(manager.cookie()))
                .andExpect(status().isCreated());
        mvc.perform(post("/api/streaks/celebrate").with(csrf()).cookie(manager.cookie()))
                .andExpect(status().isConflict());

        MvcResult unread = mvc.perform(get("/api/notifications/unread-count").cookie(winner.cookie()))
                .andExpect(status().isOk()).andReturn();
        assertThat(json.readTree(unread.getResponse().getContentAsString()).get("count").asInt()).isEqualTo(1);
    }
}
