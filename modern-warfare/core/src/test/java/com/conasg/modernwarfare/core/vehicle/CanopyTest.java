package com.conasg.modernwarfare.core.vehicle;

import com.conasg.modernwarfare.core.math.Vec3;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CanopyTest {

    /** What the game does to somebody in the air after they have moved. */
    private static Vec3 air(Vec3 v) {
        return new Vec3(v.x() * 0.91, (v.y() - 0.08) * 0.98, v.z() * 0.91);
    }

    @Test
    void slowsAFallWithinAShortDrop() {
        Vec3 v = new Vec3(0, -2.5, 0);
        double fell = 0;
        for (int i = 0; i < 60; i++) {
            Vec3 now = Canopy.ride(v, i, 0, 0, 0);
            fell -= now.y();
            v = air(now);
        }
        assertEquals(-Canopy.SINKS, Canopy.ride(v, 60, 0, 0, 0).y(), 0.03);
        assertTrue(fell < 55, "fell " + fell);
    }

    @Test
    void doesNotHoldUpWhoeverIsStillRising() {
        assertEquals(1.0, Canopy.ride(new Vec3(0, 1.0, 0), 5, 0, 0, 0).y(), 1e-9);
    }

    @Test
    void glidesTheWayTheyAskAndLosesTheSpeedOfTheirPlane() {
        Vec3 v = new Vec3(3.0, 0, 0);
        for (int i = 0; i < 100; i++) {
            v = air(Canopy.ride(v, i, 0, 1, 0));
        }
        assertEquals(0, v.x(), 0.01);
        assertTrue(v.z() > 0.05, "yaw 0 is along +z, but it went " + v);
        Vec3 left = Canopy.ride(Vec3.ZERO, 100, 0, 0, 1);
        assertTrue(left.x() > 0, "and left of that is +x");
    }
}
