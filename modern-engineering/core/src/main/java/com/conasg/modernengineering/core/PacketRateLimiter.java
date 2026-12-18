package com.conasg.modernengineering.core;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;

/**
 * Lightweight, allocation-minimal fixed-window rate limiter keyed by player/action identity.
 * Pure Java — zero Minecraft dependencies. Driven by an explicit monotonic tick counter so it is
 * completely deterministic in unit tests and immune to wall-clock jumps.
 */
public final class PacketRateLimiter<K> {

    private static final class Bucket {
        long windowStart;
        int count;

        Bucket(long windowStart, int count) {
            this.windowStart = windowStart;
            this.count = count;
        }
    }

    private final int maxPerWindow;
    private final long windowTicks;
    private final Map<K, Bucket> buckets = new HashMap<>();
    private long lastPruneTick = Long.MIN_VALUE;

    public PacketRateLimiter(int maxPerWindow, long windowTicks) {
        if (maxPerWindow <= 0) {
            throw new IllegalArgumentException("maxPerWindow must be > 0");
        }
        if (windowTicks <= 0) {
            throw new IllegalArgumentException("windowTicks must be > 0");
        }
        this.maxPerWindow = maxPerWindow;
        this.windowTicks = windowTicks;
    }

    /**
     * Attempts to consume one permit for {@code key} at {@code nowTick}.
     *
     * @return {@code true} if allowed, {@code false} if the key has exceeded its rate budget
     */
    public boolean tryAcquire(K key, long nowTick) {
        if (key == null) {
            return false;
        }
        maybePrune(nowTick);
        Bucket b = buckets.get(key);
        if (b == null) {
            buckets.put(key, new Bucket(nowTick, 1));
            return true;
        }
        if (nowTick - b.windowStart >= windowTicks || nowTick < b.windowStart) {
            b.windowStart = nowTick;
            b.count = 1;
            return true;
        }
        if (b.count < maxPerWindow) {
            b.count++;
            return true;
        }
        return false;
    }

    /** Returns {@code true} if {@code key} currently has remaining budget without consuming a permit. */
    public boolean hasBudget(K key, long nowTick) {
        Bucket b = buckets.get(key);
        if (b == null) {
            return true;
        }
        if (nowTick - b.windowStart >= windowTicks || nowTick < b.windowStart) {
            return true;
        }
        return b.count < maxPerWindow;
    }

    public void remove(K key) {
        buckets.remove(key);
    }

    public void clear() {
        buckets.clear();
        lastPruneTick = Long.MIN_VALUE;
    }

    public int trackedKeys() {
        return buckets.size();
    }

    private void maybePrune(long nowTick) {
        if (buckets.size() < 64) {
            return;
        }
        if (lastPruneTick != Long.MIN_VALUE && nowTick - lastPruneTick < windowTicks * 4) {
            return;
        }
        lastPruneTick = nowTick;
        Iterator<Bucket> it = buckets.values().iterator();
        while (it.hasNext()) {
            Bucket b = it.next();
            if (nowTick - b.windowStart >= windowTicks * 2) {
                it.remove();
            }
        }
    }
}
