package com.workspaceconnect.config;

import java.time.Duration;
import java.util.List;
import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "app")
public record AppProperties(String officeTimezone, Jwt jwt, Storage storage, Registration registration,
                            OfficeNetwork officeNetwork, Bootstrap bootstrap, Zone zone) {

    /**
     * The work zone (e.g. the team's designated area). {@code tokenSeconds} is how long a code shown on the zone
     * display stays valid. {@code secret} is an optional base64 signing key (min 32 bytes); random if empty.
     */
    public record Zone(String name, int tokenSeconds, String secret) {
    }

    public record Jwt(String secret, Duration ttl, boolean cookieSecure) {
    }

    public record Storage(String directory, long maxImageBytes) {
    }

    /** Email domains allowed to request an account. Empty means any domain. */
    public record Registration(List<String> allowedDomains) {
    }

    /**
     * Public address ranges (CIDR) of the office network. Empty means the check is not configured.
     * Only enable trustForwardedFor when the app sits behind a reverse proxy you control.
     */
    public record OfficeNetwork(List<String> allowedCidrs, boolean trustForwardedFor) {
    }

    public record Bootstrap(String adminEmail, String adminPassword, String adminName) {
    }
}
