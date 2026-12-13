package com.blog.interfaces.rest.support;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;

/** Per-process fixed-window limiter for low-volume public endpoints. */
@Component
public final class InMemoryRateLimiter {
    private static final int MAX_KEYS = 20_000;
    private static final Logger log = LoggerFactory.getLogger(InMemoryRateLimiter.class);
    private final Map<String, Window> windows = new HashMap<>();
    private long loginFailures;
    private long rateLimitedRequests;

    public synchronized void consume(String key, int limit, Duration duration) {
        long now = System.nanoTime();
        if (key.startsWith("login:")) loginFailures++;
        long windowNanos = duration.toNanos();
        Window window = windows.get(key);
        if (window == null || now - window.expiresAtNanos >= 0) {
            if (window == null && windows.size() >= MAX_KEYS) removeExpired(now);
            if (window == null && windows.size() >= MAX_KEYS) {
                rateLimitedRequests++;
                log.warn("请求限流触发：category={}, reason=capacity", category(key));
                throw new BizException(429, "请求过于频繁，请稍后重试");
            }
            windows.put(key, new Window(now + windowNanos, 1));
            return;
        }
        if (window.count >= limit) {
            rateLimitedRequests++;
            log.warn("请求限流触发：category={}, reason=window", category(key));
            throw new BizException(429, "请求过于频繁，请稍后重试");
        }
        window.count++;
    }

    public synchronized Snapshot snapshot() {
        removeExpired(System.nanoTime());
        return new Snapshot(loginFailures, rateLimitedRequests, windows.size());
    }

    private static String category(String key) {
        return key.startsWith("login:") ? "login" : key.startsWith("comment:") ? "comment" : "other";
    }

    public record Snapshot(long loginFailureAttempts, long rateLimitedRequests, int activeKeys) {}

    private void removeExpired(long now) {
        Iterator<Window> iterator = windows.values().iterator();
        while (iterator.hasNext()) {
            if (now - iterator.next().expiresAtNanos >= 0) iterator.remove();
        }
    }

    private static final class Window {
        private final long expiresAtNanos;
        private int count;
        private Window(long expiresAtNanos, int count) {
            this.expiresAtNanos = expiresAtNanos;
            this.count = count;
        }
    }
}
