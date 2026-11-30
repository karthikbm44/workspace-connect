package com.workspaceconnect.zone;

import com.workspaceconnect.common.OfficeClock;
import com.workspaceconnect.config.AppProperties;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

/**
 * Short-lived, signed codes shown on the zone display. A code is "{issuedAtEpochSeconds}.{HMAC-SHA256}" and is
 * accepted only for a few seconds after it was issued, so a photo of the screen is useless a minute later.
 * Nothing is stored: validity is checked purely from the signature and the clock.
 */
@Service
public class ZoneTokenService {

    private static final Logger log = LoggerFactory.getLogger(ZoneTokenService.class);
    private static final String HMAC = "HmacSHA256";
    private static final long CLOCK_SKEW_SECONDS = 5;
    private static final int MAX_TOKEN_LENGTH = 100;

    public record Issued(String token, Instant expiresAt) {
    }

    private final byte[] key;
    private final OfficeClock clock;
    private final Duration ttl;

    public ZoneTokenService(AppProperties props, OfficeClock clock) {
        this.clock = clock;
        AppProperties.Zone cfg = props.zone();
        this.ttl = Duration.ofSeconds(cfg.tokenSeconds());
        this.key = resolveKey(cfg.secret());
    }

    public Duration ttl() {
        return ttl;
    }

    public Issued issue() {
        Instant now = clock.now();
        long ts = now.getEpochSecond();
        return new Issued(ts + "." + sign(ts), now.plus(ttl));
    }

    public boolean isValid(String token) {
        if (token == null || token.length() > MAX_TOKEN_LENGTH) {
            return false;
        }
        String[] parts = token.split("\\.", -1);
        if (parts.length != 2) {
            return false;
        }
        long ts;
        try {
            ts = Long.parseLong(parts[0]);
        } catch (NumberFormatException e) {
            return false;
        }
        long age = clock.now().getEpochSecond() - ts;
        if (age < -CLOCK_SKEW_SECONDS || age > ttl.getSeconds()) {
            return false;
        }
        byte[] expected = sign(ts).getBytes(StandardCharsets.UTF_8);
        return MessageDigest.isEqual(expected, parts[1].getBytes(StandardCharsets.UTF_8));
    }

    private String sign(long ts) {
        try {
            Mac mac = Mac.getInstance(HMAC);
            mac.init(new SecretKeySpec(key, HMAC));
            byte[] sig = mac.doFinal(Long.toString(ts).getBytes(StandardCharsets.UTF_8));
            return Base64.getUrlEncoder().withoutPadding().encodeToString(sig);
        } catch (java.security.GeneralSecurityException e) {
            throw new IllegalStateException("Could not sign zone code", e);
        }
    }

    private static byte[] resolveKey(String configured) {
        if (configured == null || configured.isBlank()) {
            log.info("ZONE_SECRET is not set; generated a random zone-code key. Codes already on screen stop "
                    + "working after a restart and the display fetches a new one.");
            byte[] bytes = new byte[48];
            new SecureRandom().nextBytes(bytes);
            return bytes;
        }
        byte[] bytes = Base64.getDecoder().decode(configured.trim());
        if (bytes.length < 32) {
            throw new IllegalStateException("Zone secret must be at least 32 bytes (base64-encoded)");
        }
        return bytes;
    }
}
