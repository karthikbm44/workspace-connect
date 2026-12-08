package com.workspaceconnect.zone;

import static org.assertj.core.api.Assertions.assertThat;

import com.workspaceconnect.common.OfficeClock;
import com.workspaceconnect.config.AppProperties;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import org.junit.jupiter.api.Test;

class ZoneTokenServiceTest {

    private static final Instant START = Instant.parse("2026-03-02T09:00:00Z");

    private static final class MutableClock extends Clock {
        private Instant now = START;

        void advance(Duration d) {
            now = now.plus(d);
        }

        @Override
        public java.time.ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(java.time.ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return now;
        }
    }

    private final MutableClock clock = new MutableClock();

    private ZoneTokenService service(String secret) {
        AppProperties props = new AppProperties("UTC", null, null, null, null, null,
                new AppProperties.Zone("BMW area", 60, secret));
        return new ZoneTokenService(props, new OfficeClock(clock, props));
    }

    @Test
    void freshTokenIsValid() {
        ZoneTokenService s = service("");
        assertThat(s.isValid(s.issue().token())).isTrue();
    }

    @Test
    void tokenStopsWorkingAfterItsLifetime() {
        ZoneTokenService s = service("");
        String token = s.issue().token();
        clock.advance(Duration.ofSeconds(60));
        assertThat(s.isValid(token)).isTrue();
        clock.advance(Duration.ofSeconds(1));
        assertThat(s.isValid(token)).isFalse();
    }

    @Test
    void tamperedOrMalformedTokensAreRejected() {
        ZoneTokenService s = service("");
        String token = s.issue().token();
        String[] parts = token.split("\\.");
        long ts = Long.parseLong(parts[0]);
        assertThat(s.isValid(null)).isFalse();
        assertThat(s.isValid("")).isFalse();
        assertThat(s.isValid("garbage")).isFalse();
        assertThat(s.isValid("abc.def")).isFalse();
        assertThat(s.isValid(token + "x")).isFalse();
        assertThat(s.isValid((ts + 30) + "." + parts[1])).isFalse(); // forged newer timestamp, old signature
        assertThat(s.isValid(token + ".extra")).isFalse();
        assertThat(s.isValid("x".repeat(500))).isFalse();
    }

    @Test
    void tokenFromAnotherKeyIsRejected() {
        String key1 = java.util.Base64.getEncoder().encodeToString(new byte[32]);
        byte[] other = new byte[32];
        other[0] = 1;
        String key2 = java.util.Base64.getEncoder().encodeToString(other);
        assertThat(service(key2).isValid(service(key1).issue().token())).isFalse();
        assertThat(service(key1).isValid(service(key1).issue().token())).isTrue();
    }

    @Test
    void tokenFromTheFutureIsRejected() {
        ZoneTokenService s = service("");
        String token = s.issue().token();
        clock.advance(Duration.ofSeconds(-30));
        assertThat(s.isValid(token)).isFalse();
    }
}
