package com.conasg.modernwarfare.core.math;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class Vec3Test {

    private static final double TOL = 1e-9;

    private static void assertVecEquals(Vec3 expected, Vec3 actual, double tol) {
        assertEquals(expected.x(), actual.x(), tol, "x");
        assertEquals(expected.y(), actual.y(), tol, "y");
        assertEquals(expected.z(), actual.z(), tol, "z");
    }

    @Test
    void basicArithmetic() {
        Vec3 a = new Vec3(1, 2, 3);
        Vec3 b = new Vec3(4, 5, 6);
        assertVecEquals(new Vec3(5, 7, 9), a.add(b), TOL);
        assertVecEquals(new Vec3(-3, -3, -3), a.sub(b), TOL);
        assertVecEquals(new Vec3(2, 4, 6), a.scale(2), TOL);
        assertEquals(32, a.dot(b), TOL);
    }

    @Test
    void crossProductIsRightHanded() {
        assertVecEquals(new Vec3(0, 0, 1), new Vec3(1, 0, 0).cross(new Vec3(0, 1, 0)), TOL);
    }

    @Test
    void normalizeZeroStaysZero() {
        assertEquals(Vec3.ZERO, Vec3.ZERO.normalize());
    }

    @Test
    void horizontalHelpers() {
        Vec3 v = new Vec3(3, 10, 4);
        assertEquals(5, v.horizontalLength(), TOL);
        assertVecEquals(new Vec3(0.6, 0, 0.8), v.horizontalUnit(), TOL);
    }

    @Test
    void rotateAroundAxisQuarterTurn() {
        Vec3 r = new Vec3(1, 0, 0).rotateAroundAxis(Vec3.UP, Math.PI / 2);
        // +X rotated +90° about +Y goes to -Z (right-handed).
        assertVecEquals(new Vec3(0, 0, -1), r, 1e-9);
    }

    @Test
    void rotateTowardsWithinLimitReachesTarget() {
        Vec3 from = new Vec3(1, 0, 0);
        Vec3 to = new Vec3(0, 0, 1);
        // Angle between is 90°; allow 100°, so we should snap to target.
        Vec3 r = from.rotateTowards(to, Math.toRadians(100));
        assertVecEquals(to, r, 1e-9);
    }

    @Test
    void rotateTowardsClampsToMaxAngle() {
        Vec3 from = new Vec3(1, 0, 0);
        Vec3 to = new Vec3(0, 0, 1); // 90° away
        Vec3 r = from.rotateTowards(to, Math.toRadians(30));
        // Should have turned exactly 30° toward target, staying unit length.
        assertEquals(1.0, r.length(), 1e-9);
        double turned = Math.toDegrees(Math.acos(Vec3.clamp(from.dot(r), -1, 1)));
        assertEquals(30.0, turned, 1e-6);
    }

    @Test
    void rotateTowardsAntiParallelDoesNotBlowUp() {
        Vec3 from = new Vec3(1, 0, 0);
        Vec3 to = new Vec3(-1, 0, 0); // 180° away — degenerate axis
        Vec3 r = from.rotateTowards(to, Math.toRadians(45));
        assertEquals(1.0, r.length(), 1e-9);
        // Turned 45° away from the original direction.
        double turned = Math.toDegrees(Math.acos(Vec3.clamp(from.dot(r), -1, 1)));
        assertEquals(45.0, turned, 1e-6);
    }

    @Test
    void anyPerpendicularIsActuallyPerpendicular() {
        for (Vec3 v : new Vec3[]{new Vec3(0, 1, 0), new Vec3(1, 0, 0), new Vec3(2, 3, 4)}) {
            Vec3 p = v.anyPerpendicular();
            assertEquals(1.0, p.length(), 1e-9);
            assertTrue(Math.abs(v.normalize().dot(p)) < 1e-9, "perpendicular to " + v);
        }
    }
}
