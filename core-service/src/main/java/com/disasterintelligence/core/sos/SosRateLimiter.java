package com.disasterintelligence.core.sos;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;

@Component
public class SosRateLimiter {

    private final SosRateLimitProperties properties;
    private final Clock clock;
    private final Map<String, Window> windows = new HashMap<>();

    @Autowired
    public SosRateLimiter(SosRateLimitProperties properties) {
        this(properties, Clock.systemUTC());
    }

    SosRateLimiter(SosRateLimitProperties properties, Clock clock) {
        this.properties = properties;
        this.clock = clock;
    }

    public synchronized long tryAcquire(String key, int limit) {
        long now = clock.instant().getEpochSecond();
        long windowSeconds = properties.windowSeconds();
        Window window = windows.get(key);
        if (window == null || now >= window.startedAt() + windowSeconds) {
            window = new Window(now, 0);
        }
        if (window.count() >= limit) {
            windows.put(key, window);
            return Math.max(1, window.startedAt() + windowSeconds - now);
        }
        windows.put(key, new Window(window.startedAt(), window.count() + 1));
        if (windows.size() > 10000) {
            removeExpired(now, windowSeconds);
        }
        return 0;
    }

    private void removeExpired(long now, long windowSeconds) {
        Iterator<Window> iterator = windows.values().iterator();
        while (iterator.hasNext()) {
            if (now >= iterator.next().startedAt() + windowSeconds) {
                iterator.remove();
            }
        }
    }

    private record Window(long startedAt, int count) {
    }
}
