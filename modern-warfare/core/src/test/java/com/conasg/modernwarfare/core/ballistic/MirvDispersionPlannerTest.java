package com.conasg.modernwarfare.core.ballistic;

import com.conasg.modernwarfare.core.FlightStatus;
import com.conasg.modernwarfare.core.MissileState;
import com.conasg.modernwarfare.core.math.Vec3;
import com.conasg.modernwarfare.core.terrain.FlatTerrain;
import com.conasg.modernwarfare.core.warhead.InertWarhead;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class MirvDispersionPlannerTest {

    private static final double GROUND = 64.0;

    @Test
    void conventionalMirvSpreadsOrganicallyOverWideTargetZoneAndLandsOnPlannedMarks() {
        BallisticConfig cfg = BallisticConfig.defaults();
        Vec3 launch = new Vec3(0.0, GROUND + 1.0, 0.0);
        Vec3 target = new Vec3(650.0, GROUND, 0.0);

        MissileState apogee = flyToApogee(cfg, launch, target);
        List<MirvDispersionPlanner.DispersionClass> payload = List.of(
                MirvDispersionPlanner.DispersionClass.CONVENTIONAL,
                MirvDispersionPlanner.DispersionClass.CONVENTIONAL,
                MirvDispersionPlanner.DispersionClass.CONVENTIONAL,
                MirvDispersionPlanner.DispersionClass.CONVENTIONAL);

        List<MirvDispersionPlanner.RvSolution> plan =
                MirvDispersionPlanner.plan(cfg, apogee, target, payload, 4242L);
        assertEquals(4, plan.size());

        List<Vec3> impacts = new ArrayList<>();
        List<Double> impactTimes = new ArrayList<>();
        for (MirvDispersionPlanner.RvSolution sol : plan) {
            BallisticMissile rv = new BallisticMissile(
                    cfg, new InertWarhead(), new FlatTerrain(GROUND), sol.plannedTarget(),
                    Math.toRadians(55.0), Math.PI / 2.0,
                    new MissileState(sol.releasePos(), sol.releaseVelocity()), 10.0);
            for (int step = 0; step < 80 * 80 && !rv.status().isTerminal(); step++) {
                rv.step(BallisticSolver.DT);
            }
            assertEquals(FlightStatus.HIT, rv.status(),
                    "Dispersed RV must strike its own planned target cleanly");
            impacts.add(rv.impactPoint());
            impactTimes.add(rv.totalTime());
        }

        // Every pair of conventional RVs must be meaningfully spread apart (not stacked on an 8-block clump!)
        double minPairDist = Double.POSITIVE_INFINITY;
        double maxRadiusFromAim = 0.0;
        for (int i = 0; i < impacts.size(); i++) {
            double r = Math.hypot(impacts.get(i).x() - target.x(), impacts.get(i).z() - target.z());
            maxRadiusFromAim = Math.max(maxRadiusFromAim, r);
            for (int j = i + 1; j < impacts.size(); j++) {
                double d = Math.hypot(
                        impacts.get(i).x() - impacts.get(j).x(),
                        impacts.get(i).z() - impacts.get(j).z());
                minPairDist = Math.min(minPairDist, d);
            }
        }
        assertTrue(minPairDist >= 26.0,
                "Conventional MIRV RVs should spread >= 26 blocks apart, got minPairDist=" + minPairDist);
        assertTrue(maxRadiusFromAim >= 24.0 && maxRadiusFromAim <= 75.0,
                "Conventional MIRV footprint should stay in a realistic 24-75 block radius, got " + maxRadiusFromAim);

        // Impacts should arrive staggered rather than all simultaneously
        double timeSpan = impactTimes.stream().mapToDouble(Double::doubleValue).max().orElse(0)
                - impactTimes.stream().mapToDouble(Double::doubleValue).min().orElse(0);
        assertTrue(timeSpan >= 1.2, "4-RV MIRV impacts should stagger over >1.2s, got " + timeSpan);
    }

    @Test
    void nuclearMirvSpreadsMuchWiderSoMushroomCloudsStayDistinct() {
        BallisticConfig cfg = BallisticConfig.defaults();
        Vec3 launch = new Vec3(0.0, GROUND + 1.0, 0.0);
        Vec3 target = new Vec3(750.0, GROUND, 0.0);

        MissileState apogee = flyToApogee(cfg, launch, target);
        List<MirvDispersionPlanner.DispersionClass> nukes = List.of(
                MirvDispersionPlanner.DispersionClass.NUCLEAR,
                MirvDispersionPlanner.DispersionClass.NUCLEAR,
                MirvDispersionPlanner.DispersionClass.NUCLEAR,
                MirvDispersionPlanner.DispersionClass.NUCLEAR);

        List<MirvDispersionPlanner.RvSolution> plan =
                MirvDispersionPlanner.plan(cfg, apogee, target, nukes, 98765L);
        assertEquals(4, plan.size());

        List<Vec3> impacts = new ArrayList<>();
        for (MirvDispersionPlanner.RvSolution sol : plan) {
            BallisticMissile rv = new BallisticMissile(
                    cfg, new InertWarhead(), new FlatTerrain(GROUND), sol.plannedTarget(),
                    Math.toRadians(55.0), Math.PI / 2.0,
                    new MissileState(sol.releasePos(), sol.releaseVelocity()), 10.0);
            for (int step = 0; step < 80 * 90 && !rv.status().isTerminal(); step++) {
                rv.step(BallisticSolver.DT);
            }
            assertEquals(FlightStatus.HIT, rv.status(), "Nuclear MIRV RV must land accurately on its dispersed mark");
            impacts.add(rv.impactPoint());
        }

        double minPairDist = Double.POSITIVE_INFINITY;
        double maxRadius = 0.0;
        for (int i = 0; i < impacts.size(); i++) {
            double r = Math.hypot(impacts.get(i).x() - target.x(), impacts.get(i).z() - target.z());
            maxRadius = Math.max(maxRadius, r);
            for (int j = i + 1; j < impacts.size(); j++) {
                double d = Math.hypot(
                        impacts.get(i).x() - impacts.get(j).x(),
                        impacts.get(i).z() - impacts.get(j).z());
                minPairDist = Math.min(minPairDist, d);
            }
        }
        assertTrue(minPairDist >= 115.0,
                "Nuclear MIRV RVs must stay >= 115 blocks apart so mushroom clouds don't merge, got " + minPairDist);
        assertTrue(maxRadius <= 215.0,
                "Nuclear MIRV footprint should remain playable and visible in render distance, got " + maxRadius);
    }

    @Test
    void differentSeedsProduceDistinctOrganicPatterns() {
        BallisticConfig cfg = BallisticConfig.defaults();
        Vec3 launch = new Vec3(0.0, GROUND + 1.0, 0.0);
        Vec3 target = new Vec3(600.0, GROUND, 0.0);
        MissileState apogee = flyToApogee(cfg, launch, target);
        List<MirvDispersionPlanner.DispersionClass> payload = List.of(
                MirvDispersionPlanner.DispersionClass.CONVENTIONAL,
                MirvDispersionPlanner.DispersionClass.CONVENTIONAL,
                MirvDispersionPlanner.DispersionClass.CONVENTIONAL);

        List<MirvDispersionPlanner.RvSolution> a = MirvDispersionPlanner.plan(cfg, apogee, target, payload, 111L);
        List<MirvDispersionPlanner.RvSolution> b = MirvDispersionPlanner.plan(cfg, apogee, target, payload, 222L);
        assertNotEquals(a.get(0).plannedTarget(), b.get(0).plannedTarget(),
                "Different launch seeds should produce distinct randomized MIRV patterns");
    }

    private static MissileState flyToApogee(BallisticConfig cfg, Vec3 launch, Vec3 target) {
        BallisticSolver.Solution sol = BallisticSolver.solve(launch, target, cfg).orElseThrow();
        BallisticMissile bus = new BallisticMissile(
                cfg, new InertWarhead(), new FlatTerrain(GROUND), target,
                sol.loftRad(), sol.azimuthRad(), launch);
        while (!bus.status().isTerminal()) {
            bus.step(BallisticSolver.DT);
            if (bus.phase() == BallisticMissile.Phase.MIDCOURSE && bus.state().velocity().y() < 0.0) {
                return bus.state();
            }
        }
        throw new AssertionError("Bus never reached apogee");
    }
}
