package com.workspaceconnect.attendance;

import com.workspaceconnect.common.OfficeClock;
import com.workspaceconnect.common.exception.ApiException;
import com.workspaceconnect.user.User;
import com.workspaceconnect.user.UserRepository;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AttendanceService {

    static final int MAX_DAYS_AHEAD = 30;

    private final AttendanceRepository repo;
    private final UserRepository users;
    private final OfficeClock clock;

    public AttendanceService(AttendanceRepository repo, UserRepository users, OfficeClock clock) {
        this.repo = repo;
        this.users = users;
        this.clock = clock;
    }

    /** Sets the work mode for a date, creating or updating the employee's single record for that day. */
    @Transactional
    public AttendanceSession setWorkMode(Long userId, LocalDate date, WorkMode mode, boolean shared) {
        LocalDate today = clock.today();
        LocalDate workDate = date == null ? today : date;
        if (workDate.isBefore(today)) {
            throw ApiException.badRequest("Work mode cannot be changed for past dates");
        }
        if (workDate.isAfter(today.plusDays(MAX_DAYS_AHEAD))) {
            throw ApiException.badRequest("Work mode can be set at most " + MAX_DAYS_AHEAD + " days ahead");
        }
        AttendanceSession s = repo.findByUserIdAndWorkDate(userId, workDate).orElse(null);
        if (s == null) {
            return repo.save(new AttendanceSession(userId, workDate, mode, shared, clock.now()));
        }
        if (s.getStatus() == AttendanceStatus.CHECKED_IN || s.getStatus() == AttendanceStatus.COMPLETED) {
            if (s.getWorkMode() != mode) {
                throw ApiException.conflict("Work mode cannot be changed after checking in");
            }
        } else {
            s.setWorkMode(mode);
            s.setStatus(AttendanceStatus.PLANNED);
        }
        s.setShared(shared);
        return s;
    }

    @Transactional
    public AttendanceSession checkIn(Long userId, Long sessionId, Boolean onOfficeNetwork) {
        AttendanceSession s = own(userId, sessionId);
        if (s.getWorkMode() != WorkMode.OFFICE) {
            throw ApiException.badRequest("Only office sessions can be checked in");
        }
        if (!s.getWorkDate().equals(clock.today())) {
            throw ApiException.badRequest("You can only check in on the day of the session");
        }
        if (s.getStatus() != AttendanceStatus.PLANNED) {
            throw ApiException.conflict("Session is not awaiting check-in");
        }
        s.setCheckInAt(clock.now());
        s.setOnOfficeNetwork(onOfficeNetwork);
        s.setStatus(AttendanceStatus.CHECKED_IN);
        return s;
    }

    /**
     * Check-in via the rotating code in the work zone. Creates today's office record if needed, switches a planned
     * day to the office, checks the employee in and marks them as verified in the zone. Repeating it is harmless.
     */
    @Transactional
    public AttendanceSession zoneCheckIn(Long userId, Boolean onOfficeNetwork) {
        Instant now = clock.now();
        AttendanceSession s = repo.findByUserIdAndWorkDate(userId, clock.today()).orElse(null);
        if (s == null) {
            s = repo.save(new AttendanceSession(userId, clock.today(), WorkMode.OFFICE, true, now));
        }
        if (s.getStatus() == AttendanceStatus.COMPLETED || s.getStatus() == AttendanceStatus.CANCELLED) {
            throw ApiException.conflict("You have already checked out today");
        }
        if (s.getStatus() == AttendanceStatus.PLANNED) {
            s.setWorkMode(WorkMode.OFFICE);
            s.setCheckInAt(now);
            s.setOnOfficeNetwork(onOfficeNetwork);
            s.setStatus(AttendanceStatus.CHECKED_IN);
        }
        if (s.getZoneVerifiedAt() == null) {
            s.setZoneVerifiedAt(now);
        }
        return s;
    }

    @Transactional
    public AttendanceSession zoneCheckOut(Long userId) {
        AttendanceSession s = repo.findByUserIdAndWorkDate(userId, clock.today()).orElse(null);
        if (s == null || s.getStatus() != AttendanceStatus.CHECKED_IN) {
            throw ApiException.badRequest("You are not currently checked in today");
        }
        s.setCheckOutAt(clock.now());
        s.setStatus(AttendanceStatus.COMPLETED);
        return s;
    }

    @Transactional
    public AttendanceSession checkOut(Long userId, Long sessionId) {
        AttendanceSession s = own(userId, sessionId);
        if (s.getStatus() != AttendanceStatus.CHECKED_IN) {
            throw ApiException.conflict("Session is not checked in");
        }
        s.setCheckOutAt(clock.now());
        s.setStatus(AttendanceStatus.COMPLETED);
        return s;
    }

    /** The employee's record for the office-local current date, or null. */
    @Transactional(readOnly = true)
    public AttendanceSession myToday(Long userId) {
        return repo.findByUserIdAndWorkDate(userId, clock.today()).orElse(null);
    }

    @Transactional(readOnly = true)
    public List<AttendanceSession> mine(Long userId, LocalDate from, LocalDate to) {
        LocalDate start = from == null ? clock.today() : from;
        LocalDate end = to == null ? start.plusDays(6) : to;
        if (end.isBefore(start) || start.plusDays(62).isBefore(end)) {
            throw ApiException.badRequest("Invalid date range");
        }
        return repo.findByUserIdAndWorkDateBetweenOrderByWorkDateAsc(userId, start, end);
    }

    public record Presence(User user, AttendanceSession session) {
    }

    /** Only entries the employee chose to share, for active accounts. */
    @Transactional(readOnly = true)
    public List<Presence> teamToday() {
        List<AttendanceSession> sessions = repo.findByWorkDateAndSharedTrueAndStatusNot(clock.today(),
                AttendanceStatus.CANCELLED);
        Map<Long, User> byId = users.findAllById(sessions.stream().map(AttendanceSession::getUserId).toList())
                .stream().collect(Collectors.toMap(User::getId, Function.identity()));
        return sessions.stream()
                .filter(s -> byId.containsKey(s.getUserId()) && byId.get(s.getUserId()).isActive())
                .map(s -> new Presence(byId.get(s.getUserId()), s))
                .sorted((a, b) -> a.user().getFullName().compareToIgnoreCase(b.user().getFullName()))
                .toList();
    }

    private AttendanceSession own(Long userId, Long sessionId) {
        return repo.findByIdAndUserId(sessionId, userId)
                .orElseThrow(() -> ApiException.notFound("Attendance record not found"));
    }
}
