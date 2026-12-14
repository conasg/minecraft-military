package com.conasg.modernwarfare.core.ballistic;

import com.conasg.modernwarfare.core.MissileState;
import com.conasg.modernwarfare.core.math.Vec3;
import com.conasg.modernwarfare.core.terrain.FlatTerrain;
import com.conasg.modernwarfare.core.warhead.InertWarhead;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class ReentryRibbonBuilderTest {

    @Test
    void marvReentryRibbonHasZeroAdjacentQuadOverlapFromMultipleCameraAngles() {
        double ground = 64.0;
        BallisticConfig cfg = BallisticConfig.defaults();
        Vec3 launch = new Vec3(0.0, ground + 1.0, 0.0);
        Vec3 target = new Vec3(520.0, ground, 0.0);
        BallisticSolver.Solution sol = BallisticSolver.solve(launch, target, cfg).orElseThrow();

        BallisticMissile missile = new BallisticMissile(
                cfg, new InertWarhead(), new FlatTerrain(ground), target,
                sol.loftRad(), sol.azimuthRad(), launch);
        missile.enableMarv(777L);

        // Record 20 Hz reentry positions exactly like BallisticReentryRenderer
        List<Vec3> tickPositions = new ArrayList<>();
        List<Double> tickTimes = new ArrayList<>();
        int substepsPerTick = 4; // DT = 1/80 -> 4 substeps = 1/20s tick
        int step = 0;
        while (!missile.status().isTerminal() && step < 80 * 120) {
            missile.step(BallisticSolver.DT);
            step++;
            if (step % substepsPerTick == 0 && missile.inTerminalAirspace()) {
                tickPositions.add(missile.state().position());
                tickTimes.add(missile.totalTime());
            }
        }
        assertTrue(tickPositions.size() >= 15, "Expected at least 15 reentry ticks, got " + tickPositions.size());

        double endT = tickTimes.getLast();
        List<ReentryRibbonBuilder.Sample> samples = new ArrayList<>(tickPositions.size());
        for (int i = 0; i < tickPositions.size(); i++) {
            samples.add(new ReentryRibbonBuilder.Sample(tickPositions.get(i), endT - tickTimes.get(i), 0.6f));
        }

        // Verify zero screen-space backward overlap across 6 distinct observer viewpoints!
        Vec3[] cameras = {
                new Vec3(target.x() - 70.0, ground + 2.0, 0.0),
                new Vec3(target.x() + 80.0, ground + 2.0, 0.0),
                new Vec3(target.x(), ground + 2.0, 95.0),
                new Vec3(target.x() - 120.0, ground + 18.0, -140.0),
                new Vec3(target.x() + 180.0, ground + 5.0, 160.0),
                new Vec3(target.x() - 20.0, ground + 2.0, 35.0)
        };

        for (Vec3 cam : cameras) {
            List<ReentryRibbonBuilder.RibbonSlice> slices =
                    ReentryRibbonBuilder.build(samples, cam, false, true, 8.5);
            assertTrue(slices.size() >= 40, "Chaikin subdivision should produce a smooth high-density ribbon");

            // Build orthonormal camera screen frame looking toward midpoint of the trail
            Vec3 lookTarget = slices.get(slices.size() / 2).center();
            Vec3 forward = lookTarget.sub(cam).normalize();
            Vec3 rightAxis = forward.cross(Vec3.UP).normalize();
            Vec3 upAxis = rightAxis.cross(forward).normalize();

            for (int i = 1; i < slices.size(); i++) {
                ReentryRibbonBuilder.RibbonSlice prev = slices.get(i - 1);
                ReentryRibbonBuilder.RibbonSlice cur = slices.get(i);

                double[] pL0 = project2D(prev.left(), cam, forward, rightAxis, upAxis);
                double[] pR0 = project2D(prev.right(), cam, forward, rightAxis, upAxis);
                double[] pL1 = project2D(cur.left(), cam, forward, rightAxis, upAxis);
                double[] pR1 = project2D(cur.right(), cam, forward, rightAxis, upAxis);
                if (pL0 == null || pR0 == null || pL1 == null || pR1 == null) {
                    continue;
                }

                // Signed 2D cross product of (R0 - L0) with (L1 - L0) and (R1 - L0) must have the SAME
                // non-negative orientation as (center1 - center0) — proving zero backward overlap across exit edge!
                double[] pC0 = project2D(prev.center(), cam, forward, rightAxis, upAxis);
                double[] pC1 = project2D(cur.center(), cam, forward, rightAxis, upAxis);
                double ex = pR0[0] - pL0[0];
                double ey = pR0[1] - pL0[1];
                double refCross = ex * (pC1[1] - pC0[1]) - ey * (pC1[0] - pC0[0]);
                if (Math.abs(refCross) < 1.0E-9) {
                    continue;
                }
                double sign = Math.signum(refCross);
                double cL = (ex * (pL1[1] - pL0[1]) - ey * (pL1[0] - pL0[0])) * sign;
                double cR = (ex * (pR1[1] - pL0[1]) - ey * (pR1[0] - pL0[0])) * sign;

                assertTrue(cL >= -1.0E-6,
                        "Left edge folded backward over previous quad at slice " + i + " for cam=" + cam + " (cL=" + cL + ")");
                assertTrue(cR >= -1.0E-6,
                        "Right edge folded backward over previous quad at slice " + i + " for cam=" + cam + " (cR=" + cR + ")");
            }
        }
    }

    private static double[] project2D(Vec3 world, Vec3 cam, Vec3 fwd, Vec3 right, Vec3 up) {
        Vec3 rel = world.sub(cam);
        double z = rel.dot(fwd);
        if (z <= 0.5) {
            return null;
        }
        return new double[]{rel.dot(right) / z, rel.dot(up) / z};
    }
}
