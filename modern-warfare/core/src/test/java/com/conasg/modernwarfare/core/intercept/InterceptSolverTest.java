package com.conasg.modernwarfare.core.intercept;

import com.conasg.modernwarfare.core.math.Vec3;
import org.junit.jupiter.api.Test;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class InterceptSolverTest {

    private static final Vec3 ORIGIN = Vec3.ZERO;

    /** The ABM case: a coasting ballistic target accelerates under gravity; the solve must meet
     * the ARC, i.e. the returned point equals the target's propagated position at the met time. */
    @Test
    void acceleratingTargetIsMetOnItsArc() {
        Vec3 launch = new Vec3(0, 65, 0);
        Vec3 targetPos = new Vec3(400, 500, 0);
        Vec3 targetVel = new Vec3(-60, -40, 0);
        Vec3 gravity = new Vec3(0, -20, 0);
        Optional<InterceptSolver.Solution> s =
                InterceptSolver.solve(launch, 130, targetPos, targetVel, gravity);
        assertTrue(s.isPresent(), "a 130 b/s interceptor should catch this arc");
        double t = s.get().time();
        Vec3 expected = targetPos.add(targetVel.scale(t)).add(gravity.scale(0.5 * t * t));
        assertEquals(0.0, expected.distance(s.get().point()), 1e-3, "point must lie on the arc");
        assertEquals(launch.distance(s.get().point()), 130 * t, 0.05, "flight time must match range");
    }

    @Test
    void zeroAccelerationMatchesTheQuadraticSolve() {
        Vec3 targetPos = new Vec3(200, 80, 50);
        Vec3 targetVel = new Vec3(-25, 0, 10);
        Optional<InterceptSolver.Solution> quad = InterceptSolver.solve(ORIGIN, 60, targetPos, targetVel);
        Optional<InterceptSolver.Solution> iter =
                InterceptSolver.solve(ORIGIN, 60, targetPos, targetVel, Vec3.ZERO);
        assertTrue(quad.isPresent() && iter.isPresent());
        assertEquals(quad.get().time(), iter.get().time(), 1e-9);
    }

    @Test
    void unreachableAcceleratingTargetIsRejected() {
        // Fleeing faster than the interceptor and accelerating away: no solution.
        Optional<InterceptSolver.Solution> s = InterceptSolver.solve(
                ORIGIN, 40, new Vec3(300, 100, 0), new Vec3(60, 0, 0), new Vec3(5, 0, 0));
        assertTrue(s.isEmpty(), "an accelerating runaway must be rejected");
    }

    @Test
    void stationaryTargetIsStraightLineTime() {
        Optional<InterceptSolver.Solution> s =
                InterceptSolver.solve(ORIGIN, 60, new Vec3(120, 0, 0), Vec3.ZERO);
        assertTrue(s.isPresent());
        assertEquals(120.0 / 60.0, s.get().time(), 1e-9);
        assertEquals(120.0, s.get().point().x(), 1e-9);
    }

    @Test
    void headOnClosesAtCombinedSpeed() {
        // target 100 away closing at 30; interceptor 60 -> meet at t = 100/90.
        Optional<InterceptSolver.Solution> s =
                InterceptSolver.solve(ORIGIN, 60, new Vec3(100, 0, 0), new Vec3(-30, 0, 0));
        assertTrue(s.isPresent());
        assertEquals(100.0 / 90.0, s.get().time(), 1e-6);
        assertEquals(100.0 - 30.0 * (100.0 / 90.0), s.get().point().x(), 1e-4);
    }

    @Test
    void crossingTargetIsLedAhead() {
        // target due north, crossing east at 30; the intercept point is ahead of it (east).
        Optional<InterceptSolver.Solution> s =
                InterceptSolver.solve(ORIGIN, 60, new Vec3(0, 0, 100), new Vec3(30, 0, 0));
        assertTrue(s.isPresent());
        assertTrue(s.get().point().x() > 0, "intercept should lead the target's motion (+x)");
        assertEquals(100.0, s.get().point().z(), 1e-6);
    }

    @Test
    void aFasterTargetFleeingCannotBeCaught() {
        // target moving away at 80 while the interceptor only does 60.
        Optional<InterceptSolver.Solution> s =
                InterceptSolver.solve(ORIGIN, 60, new Vec3(100, 0, 0), new Vec3(80, 0, 0));
        assertTrue(s.isEmpty());
    }

    @Test
    void equalSpeedClosingStillSolves() {
        // target closing at exactly the interceptor's speed -> the degenerate (linear) branch.
        Optional<InterceptSolver.Solution> s =
                InterceptSolver.solve(ORIGIN, 60, new Vec3(120, 0, 0), new Vec3(-60, 0, 0));
        assertTrue(s.isPresent());
        assertEquals(120.0 / 120.0, s.get().time(), 1e-9); // closing speed 120 over range 120
    }
}
