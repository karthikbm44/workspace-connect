package com.workspaceconnect.common;

import com.workspaceconnect.config.AppProperties;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import org.springframework.stereotype.Component;

/** Single source of "now" and office-local dates. */
@Component
public class OfficeClock {

    private final Clock clock;
    private final ZoneId zone;

    public OfficeClock(Clock clock, AppProperties props) {
        this.clock = clock;
        this.zone = ZoneId.of(props.officeTimezone());
    }

    public Instant now() {
        return clock.instant();
    }

    public LocalDate today() {
        return LocalDate.ofInstant(clock.instant(), zone);
    }

    public ZoneId zone() {
        return zone;
    }

    public Instant startOfDay(LocalDate date) {
        return date.atStartOfDay(zone).toInstant();
    }

    public LocalDate dateOf(Instant instant) {
        return LocalDate.ofInstant(instant, zone);
    }
}
