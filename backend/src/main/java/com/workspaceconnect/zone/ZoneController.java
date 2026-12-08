package com.workspaceconnect.zone;

import com.workspaceconnect.attendance.AttendanceController.AttendanceResponse;
import com.workspaceconnect.attendance.AttendanceService;
import com.workspaceconnect.attendance.OfficeNetworkService;
import com.workspaceconnect.common.exception.ApiException;
import com.workspaceconnect.security.CurrentUser;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/zone")
public class ZoneController {

    public record TokenResponse(String token, Instant expiresAt, int refreshSeconds, String zoneName) {
    }

    public record ZoneCheckInRequest(@NotBlank @Size(max = 100) String token) {
    }

    private final ZoneTokenService tokens;
    private final ZoneService zone;
    private final AttendanceService attendance;
    private final OfficeNetworkService network;

    public ZoneController(ZoneTokenService tokens, ZoneService zone, AttendanceService attendance,
                          OfficeNetworkService network) {
        this.tokens = tokens;
        this.zone = zone;
        this.attendance = attendance;
        this.network = network;
    }

    /** Fetched by the screen in the work zone. Only facility and admin accounts can open the display. */
    @GetMapping("/token")
    @PreAuthorize("hasAnyRole('FACILITY','ADMIN')")
    public TokenResponse token() {
        ZoneTokenService.Issued issued = tokens.issue();
        return new TokenResponse(issued.token(), issued.expiresAt(), (int) (tokens.ttl().getSeconds() / 2),
                zone.zoneName());
    }

    /** An employee scanned the code on the display. Checks them in and marks them as verified in the zone. */
    @PostMapping("/check-in")
    public AttendanceResponse checkIn(@Valid @RequestBody ZoneCheckInRequest req, HttpServletRequest request) {
        if (!tokens.isValid(req.token())) {
            throw ApiException.badRequest("This code has expired. Scan the code on the screen again.");
        }
        return AttendanceResponse.from(attendance.zoneCheckIn(CurrentUser.id(), network.check(request)));
    }

    /** An employee scanned the code on the display to check out. */
    @PostMapping("/check-out")
    public AttendanceResponse checkOut(@Valid @RequestBody ZoneCheckInRequest req) {
        if (!tokens.isValid(req.token())) {
            throw ApiException.badRequest("This code has expired. Scan the code on the screen again.");
        }
        return AttendanceResponse.from(attendance.zoneCheckOut(CurrentUser.id()));
    }

    @GetMapping("/today")
    @PreAuthorize("hasAnyRole('MANAGER','ADMIN')")
    public ZoneService.Today today() {
        return zone.today();
    }
}
