package com.conasg.modernwarfare.core.flight;

import com.conasg.modernwarfare.core.math.Vec3;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CradleDropTest {

    private static final Vec3 UP_THE_RAIL = new Vec3(1, 1, 0).normalize();

    /** Even a drone that went on at the same speed would leave it behind, and it never comes back up into it. */
    @Test
    void itFallsAwayBelowAndBehind() {
        double speed = new RailLaunch(Vec3.ZERO, UP_THE_RAIL).at(RailLaunch.RUN_UP + RailLaunch.BOOST).speed();
        CradleDrop drop = new CradleDrop(Vec3.ZERO, UP_THE_RAIL.scale(speed), new Vec3(1, -1, 0).normalize());
        assertEquals(0, drop.at(0).length(), 1e-9);
        double before = 0;
        for (int tick = 1; tick < 60; tick++) {
            Vec3 apart = drop.at(tick / 20.0).sub(UP_THE_RAIL.scale(speed * tick / 20.0));
            double below = apart.dot(new Vec3(1, -1, 0).normalize());
            assertTrue(below > before, "still further below");
            assertTrue(apart.dot(UP_THE_RAIL) < 0, "and behind");
            before = below;
        }
        assertTrue(drop.at(6).y() < 0, "it comes down");
    }
}
