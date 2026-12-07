package com.disasterintelligence.core.sos;

import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;

import static org.junit.jupiter.api.Assertions.assertEquals;

class SosRateLimiterTest {

    @Test
    void enforcesConfiguredLimitAndResetsAfterWindow() {
        MutableClock clock = new MutableClock(Instant.parse("2026-12-07T08:00:00Z"));
        SosRateLimiter rateLimiter = new SosRateLimiter(
                new SosRateLimitProperties(2, 1, 60),
                clock
        );

        assertEquals(0, rateLimiter.tryAcquire("ip:192.0.2.1", 2));
        assertEquals(0, rateLimiter.tryAcquire("ip:192.0.2.1", 2));
        assertEquals(60, rateLimiter.tryAcquire("ip:192.0.2.1", 2));

        clock.advanceSeconds(60);
        assertEquals(0, rateLimiter.tryAcquire("ip:192.0.2.1", 2));
    }

    private static final class MutableClock extends Clock {

        private Instant instant;

        private MutableClock(Instant instant) {
            this.instant = instant;
        }

        void advanceSeconds(long seconds) {
            instant = instant.plusSeconds(seconds);
        }

        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return instant;
        }
    }
}
