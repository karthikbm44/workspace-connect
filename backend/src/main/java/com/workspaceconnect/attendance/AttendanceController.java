package com.workspaceconnect.attendance;

import com.workspaceconnect.security.CurrentUser;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/attendance")
public class AttendanceController {

    public record SetWorkModeRequest(LocalDate workDate, @NotNull WorkMode workMode, Boolean shared) {
    }

    /** The employee's own record. {@code onOfficeNetwork} is never exposed to teammates. */
    public record AttendanceResponse(Long id, LocalDate workDate, WorkMode workMode, boolean shared,
                                     AttendanceStatus status, Instant checkInAt, Instant checkOutAt,
                                     Boolean onOfficeNetwork, Instant zoneVerifiedAt) {
        public static AttendanceResponse from(AttendanceSession s) {
            return new AttendanceResponse(s.getId(), s.getWorkDate(), s.getWorkMode(), s.isShared(), s.getStatus(),
                    s.getCheckInAt(), s.getCheckOutAt(), s.getOnOfficeNetwork(), s.getZoneVerifiedAt());
        }
    }

    public record PresenceResponse(Long userId, String fullName, WorkMode workMode, AttendanceStatus status,
                                   Instant checkInAt, Instant checkOutAt) {
    }

    private final AttendanceService service;
    private final OfficeNetworkService network;

    public AttendanceController(AttendanceService service, OfficeNetworkService network) {
        this.service = service;
        this.network = network;
    }

    /** Lets the UI explain whether office-network verification is turned on. */
    @GetMapping("/verification")
    public java.util.Map<String, Boolean> verification() {
        return java.util.Map.of("networkCheckConfigured", network.isConfigured());
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public AttendanceResponse setWorkMode(@Valid @RequestBody SetWorkModeRequest req) {
        boolean shared = req.shared() == null || req.shared();
        return AttendanceResponse.from(service.setWorkMode(CurrentUser.id(), req.workDate(), req.workMode(), shared));
    }

    @PostMapping("/{id}/check-in")
    public AttendanceResponse checkIn(@PathVariable Long id, jakarta.servlet.http.HttpServletRequest request) {
        return AttendanceResponse.from(service.checkIn(CurrentUser.id(), id, network.check(request)));
    }

    @PostMapping("/{id}/check-out")
    public AttendanceResponse checkOut(@PathVariable Long id) {
        return AttendanceResponse.from(service.checkOut(CurrentUser.id(), id));
    }

    @GetMapping("/me/today")
    public AttendanceResponse myToday() {
        AttendanceSession s = service.myToday(CurrentUser.id());
        return s == null ? null : AttendanceResponse.from(s);
    }

    @GetMapping("/me")
    public List<AttendanceResponse> mine(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        return service.mine(CurrentUser.id(), from, to).stream().map(AttendanceResponse::from).toList();
    }

    @GetMapping("/team/today")
    public List<PresenceResponse> teamToday() {
        return service.teamToday().stream()
                .map(p -> new PresenceResponse(p.user().getId(), p.user().getFullName(), p.session().getWorkMode(),
                        p.session().getStatus(), p.session().getCheckInAt(), p.session().getCheckOutAt()))
                .toList();
    }
}
