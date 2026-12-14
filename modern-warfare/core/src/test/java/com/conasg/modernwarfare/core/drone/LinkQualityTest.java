package com.conasg.modernwarfare.core.drone;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The static curve and the lost-link dwell — what the FPV HUD and the crash logic key on. */
class LinkQualityTest {

    private static final double RANGE = 200;

    @Test
    void perfectCloseInAndZeroBeyondFullRange() {
        assertEquals(1.0, LinkQuality.quality(0, RANGE), 1e-9);
        assertEquals(1.0, LinkQuality.quality(60, RANGE), 1e-9);
        assertEquals(0.0, LinkQuality.quality(200, RANGE), 1e-9);
        assertEquals(0.0, LinkQuality.quality(500, RANGE), 1e-9);
    }

    @Test
    void staticBuildsGraduallyNotAsACliff() {
        double previous = 1.0;
        for (double d = 70; d <= 200; d += 10) {
            double q = LinkQuality.quality(d, RANGE);
            assertTrue(q <= previous, "quality should never improve with distance");
            // Gradual: no 10-block step may cost more than a quarter of the signal.
            assertTrue(previous - q < 0.25, "cliff at " + d + ": " + previous + " -> " + q);
            previous = q;
        }
        assertTrue(LinkQuality.quality(120, RANGE) > 0.5, "mid-range should still fly cleanly");
        assertTrue(LinkQuality.quality(180, RANGE) > 0.05, "even near the edge it degrades, not dies");
    }

    @Test
    void smoothingGlidesInsteadOfStepping() {
        LinkQuality.Tracker tracker = new LinkQuality.Tracker();
        // Jump from perfect to dead air: the on-screen value must move gradually.
        double q = tracker.update(500, RANGE, 1.0 / 20);
        assertTrue(q > 0.85, "one tick must not slam the static on, got " + q);
        for (int i = 0; i < 10; i++) {
            q = tracker.update(500, RANGE, 1.0 / 20);
        }
        assertTrue(q > 0.25, "half a second in, the picture should still be degrading, got " + q);
    }

    @Test
    void lostLinkNeedsASustainedDeadLink() {
        LinkQuality.Tracker tracker = new LinkQuality.Tracker();
        // A brief dropout must NOT drop the drone...
        for (int i = 0; i < 10; i++) {
            tracker.update(500, RANGE, 1.0 / 20);
        }
        assertFalse(tracker.lost(), "a blip should not kill the link");
        // ...recovering restores it...
        for (int i = 0; i < 40; i++) {
            tracker.update(50, RANGE, 1.0 / 20);
        }
        assertFalse(tracker.lost());
        assertTrue(tracker.quality() > 0.8, "smoothed quality should recover");
        // ...but a sustained dead link does.
        for (int i = 0; i < 100; i++) {
            tracker.update(500, RANGE, 1.0 / 20);
        }
        assertTrue(tracker.lost(), "five seconds of dead air should drop the drone");
    }
}
