package com.workspaceconnect.streak;

import com.workspaceconnect.security.CurrentUser;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/streaks")
public class StreakController {

    private final StreakService service;

    public StreakController(StreakService service) {
        this.service = service;
    }

    /** Your streak and badges, the weekly and monthly leaderboards and the champions of the last few months. */
    @GetMapping("/overview")
    public StreakService.Overview overview() {
        return service.overview(CurrentUser.id());
    }

    /** Restores the missed working days before your streak (once a month) so the streak carries on. */
    @PostMapping("/restore")
    public StreakService.Restore restore() {
        return service.restore(CurrentUser.id());
    }

    /** Managers and admins announce last month's champions on the team feed. */
    @PostMapping("/celebrate")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAnyRole('MANAGER','ADMIN')")
    public Map<String, Long> celebrate() {
        return Map.of("postId", service.celebrate(CurrentUser.id()));
    }
}
