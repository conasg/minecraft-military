package com.conasg.modernwarfare.core.vehicle;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.conasg.modernwarfare.core.math.Vec3;
import java.util.function.DoubleBinaryOperator;
import org.junit.jupiter.api.Test;

class GroundAheadTest {

    private static double flat(double x, double z) {
        return 0;
    }

    /** A mountain that rises from z = 300. */
    private static double mountain(double x, double z) {
        return Math.clamp((z - 300) * 3, 0, 150);
    }

    private static VehicleState at(double height, double z, Vec3 velocity) {
        return new VehicleState(new Vec3(0, height, z), VehicleState.facing(0), velocity, Vec3.ZERO, 0, 0);
    }

    private static GroundAhead plane(DoubleBinaryOperator land, double height, double z, Vec3 velocity) {
        return GroundAhead.plane(at(height, z, velocity), land, false);
    }

    @Test
    void aMountainAheadIsTerrainThenPullUp() {
        Vec3 level = new Vec3(0, 0, 60);
        assertEquals(GroundAhead.CLEAR, plane(GroundAheadTest::mountain, 80, -200, level));
        assertEquals(GroundAhead.TERRAIN, plane(GroundAheadTest::mountain, 80, 60, level));
        assertEquals(GroundAhead.TERRAIN, plane(GroundAheadTest::mountain, 80, 160, level));
        assertEquals(GroundAhead.PULL_UP, plane(GroundAheadTest::mountain, 80, 215, level));
        // Over the top, or past it
        assertEquals(GroundAhead.CLEAR, plane(GroundAheadTest::mountain, 200, 200, level));
        assertEquals(GroundAhead.CLEAR, plane(GroundAheadTest::mountain, 80, 200, new Vec3(60, 0, 0)));
    }

    @Test
    void aDiveIsNotAMountain() {
        Vec3 dive = new Vec3(0, -30, 45);
        assertEquals(GroundAhead.CLEAR, plane(GroundAheadTest::flat, 180, 0, dive));
        assertEquals(GroundAhead.PULL_UP, plane(GroundAheadTest::flat, 80, 0, dive));
        assertEquals(GroundAhead.LOW, plane(GroundAheadTest::flat, 40, 0, new Vec3(0, -6, 60)));
        assertEquals(GroundAhead.CLEAR, plane(GroundAheadTest::flat, 40, 0, new Vec3(0, 0, 60)));
        assertEquals(GroundAhead.CLEAR, GroundAhead.plane(at(10, 0, new Vec3(0, -6, 30)), GroundAheadTest::flat, true));
    }

    @Test
    void unknownLandIsNoDanger() {
        assertEquals(GroundAhead.CLEAR, plane((x, z) -> Double.NaN, 5, 0, new Vec3(0, -30, 60)));
    }

    @Test
    void aHelicopterMayLand() {
        for (double height = 20; height > 0; height -= 0.5) {
            GroundAhead now = GroundAhead.helicopter(at(height, 0, new Vec3(0, -9, 0)), GroundAheadTest::flat);
            assertEquals(height < 16 ? GroundAhead.LOW : GroundAhead.CLEAR, now);
        }
        assertEquals(GroundAhead.CLEAR, GroundAhead.helicopter(at(3, 0, new Vec3(0, -3, 0)), GroundAheadTest::flat));
        assertEquals(GroundAhead.PULL_UP, GroundAhead.helicopter(at(15, 0, new Vec3(0, -14, 0)), GroundAheadTest::flat));
        assertEquals(GroundAhead.PULL_UP, GroundAhead.helicopter(at(20, 270, new Vec3(0, 0, 35)), GroundAheadTest::mountain));
        // Low and fast over flat land is what they do
        assertEquals(GroundAhead.CLEAR, GroundAhead.helicopter(at(5, 0, new Vec3(0, 0, 40)), GroundAheadTest::flat));
    }
}
