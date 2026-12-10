package com.workspaceconnect.zone;

import com.workspaceconnect.attendance.AttendanceRepository;
import com.workspaceconnect.attendance.AttendanceSession;
import com.workspaceconnect.attendance.AttendanceStatus;
import com.workspaceconnect.attendance.WorkMode;
import com.workspaceconnect.common.OfficeClock;
import com.workspaceconnect.config.AppProperties;
import com.workspaceconnect.user.Role;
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

/** Manager view of who is in the work zone today, based on rotating-code check-ins. */
@Service
public class ZoneService {

    public enum State {
        /** Checked in and scanned the zone code. */
        IN_ZONE,
        /** Checked in but did not scan the zone code. */
        CHECKED_IN_NOT_IN_ZONE,
        /** Said they would be in the office but have not checked in. */
        NOT_ARRIVED,
        /** Checked out for the day. */
        CHECKED_OUT,
        WFH,
        /** No status set today. */
        NO_STATUS
    }

    public record Member(Long userId, String fullName, State state, Instant checkInAt, Instant checkOutAt,
                         Instant zoneVerifiedAt) {
    }

    public record Today(String zoneName, LocalDate date, Map<State, Long> counts, List<Member> members) {
    }

    private final AttendanceRepository attendance;
    private final UserRepository users;
    private final OfficeClock clock;
    private final AppProperties props;

    public ZoneService(AttendanceRepository attendance, UserRepository users, OfficeClock clock, AppProperties props) {
        this.attendance = attendance;
        this.users = users;
        this.clock = clock;
        this.props = props;
    }

    public String zoneName() {
        return props.zone().name();
    }

    @Transactional(readOnly = true)
    public Today today() {
        LocalDate today = clock.today();
        Map<Long, AttendanceSession> sessions = attendance.findByWorkDateBetween(today, today).stream()
                .filter(s -> s.getStatus() != AttendanceStatus.CANCELLED)
                .collect(Collectors.toMap(AttendanceSession::getUserId, Function.identity()));

        List<Member> members = users.findByActiveTrueOrderByFullNameAsc().stream()
                .filter(u -> u.getRole() == Role.EMPLOYEE)
                .map(u -> member(u, sessions.get(u.getId())))
                .toList();

        Map<State, Long> counts = new java.util.EnumMap<>(State.class);
        for (State s : State.values()) {
            counts.put(s, 0L);
        }
        members.forEach(m -> counts.merge(m.state(), 1L, Long::sum));
        return new Today(zoneName(), today, counts, members);
    }

    private static Member member(User u, AttendanceSession s) {
        if (s == null) {
            return new Member(u.getId(), u.getFullName(), State.NO_STATUS, null, null, null);
        }
        State state;
        if (s.getWorkMode() == WorkMode.WFH) {
            state = State.WFH;
        } else if (s.getStatus() == AttendanceStatus.COMPLETED) {
            state = State.CHECKED_OUT;
        } else if (s.getStatus() == AttendanceStatus.CHECKED_IN) {
            state = s.getZoneVerifiedAt() != null ? State.IN_ZONE : State.CHECKED_IN_NOT_IN_ZONE;
        } else {
            state = State.NOT_ARRIVED;
        }
        return new Member(u.getId(), u.getFullName(), state, s.getCheckInAt(), s.getCheckOutAt(),
                s.getZoneVerifiedAt());
    }
}
