package com.conasg.modernengineering.core;

import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class PacketRateLimiterTest {

    @Test
    void enforcesWindowBudgetAndResetsCleanly() {
        PacketRateLimiter<UUID> limiter = new PacketRateLimiter<>(3, 20);
        UUID player = UUID.randomUUID();

        assertTrue(limiter.tryAcquire(player, 100));
        assertTrue(limiter.tryAcquire(player, 105));
        assertTrue(limiter.tryAcquire(player, 110));
        assertFalse(limiter.tryAcquire(player, 115));
        assertFalse(limiter.hasBudget(player, 119));

        // Window expires at tick 120
        assertTrue(limiter.hasBudget(player, 120));
        assertTrue(limiter.tryAcquire(player, 120));
        assertTrue(limiter.tryAcquire(player, 121));
    }

    @Test
    void isolatesKeysAndPrunesStaleEntries() {
        PacketRateLimiter<String> limiter = new PacketRateLimiter<>(1, 10);
        for (int i = 0; i < 70; i++) {
            assertTrue(limiter.tryAcquire("k" + i, 0));
        }
        assertEquals(70, limiter.trackedKeys());

        // Advance well past 2 * windowTicks and trigger a new acquire to prune stale buckets
        assertTrue(limiter.tryAcquire("fresh", 100));
        assertEquals(1, limiter.trackedKeys());
    }
}
