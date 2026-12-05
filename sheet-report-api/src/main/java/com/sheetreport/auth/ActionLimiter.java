package com.sheetreport.auth;

import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/** Allows at most N actions per key within a time window (for resend and reset emails). In-memory: per server instance. */
@Component
public class ActionLimiter {

    private final Map<String, Deque<Long>> events = new ConcurrentHashMap<>();

    /** Records the action and returns true if allowed; returns false (without recording) once the limit is reached. */
    public boolean tryAcquire(String key, int max, Duration window) {
        Deque<Long> q = events.computeIfAbsent(key, k -> new ArrayDeque<>());
        long now = System.currentTimeMillis();
        synchronized (q) {
            while (!q.isEmpty() && q.peekFirst() < now - window.toMillis()) q.pollFirst();
            if (q.size() >= max) return false;
            q.addLast(now);
            return true;
        }
    }
}
