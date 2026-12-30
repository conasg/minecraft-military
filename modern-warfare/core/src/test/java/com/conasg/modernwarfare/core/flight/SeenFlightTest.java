package com.conasg.modernwarfare.core.flight;

import com.conasg.modernwarfare.core.math.Vec3;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SeenFlightTest {

    private static final Vec3 AHEAD = new Vec3(1, 0, 0);

    /** The server stops for a moment and then goes on from where it was, as when land has to be made. */
    @Test
    void aStutterNeitherTurnsItNorPullsItBack() {
        double server = 0;
        double shown = 0;
        double side = 0;
        for (int tick = 0; tick < 60; tick++) {
            boolean late = tick >= 20 && tick < 25;
            server += late ? 0 : 1;
            Vec3 moved = late ? AHEAD : new Vec3((server - shown) / 2, 0, (tick % 2 == 0 ? 0.02 : -0.02) - side);
            Vec3 course = SeenFlight.course(moved, AHEAD);
            assertTrue(Math.abs(Math.toDegrees(Math.atan2(course.z(), course.x()))) < 20, "tick " + tick + " points " + course);
            if (!SeenFlight.slipsBack(moved, AHEAD)) {
                assertTrue(moved.x() >= 0, "tick " + tick);
                shown += moved.x();
                side += moved.z();
            }
        }
        assertEquals(server, shown, 2.5, "it catches up");
    }

    @Test
    void itFollowsABendAndAnythingStill() {
        Vec3 bend = new Vec3(1, 0, 0.1);
        assertEquals(bend, SeenFlight.course(bend, AHEAD));
        assertEquals(bend, SeenFlight.course(bend, Vec3.ZERO));
        assertFalse(SeenFlight.slipsBack(new Vec3(-40, 0, 0), AHEAD), "it was put somewhere else");
    }
}
