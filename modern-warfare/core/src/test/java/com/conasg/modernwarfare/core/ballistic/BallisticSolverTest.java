package com.conasg.modernwarfare.core.ballistic;

import com.conasg.modernwarfare.core.FlightStatus;
import com.conasg.modernwarfare.core.math.Vec3;
import com.conasg.modernwarfare.core.terrain.FlatTerrain;
import com.conasg.modernwarfare.core.terrain.TerrainSampler;
import com.conasg.modernwarfare.core.warhead.WarheadRegistry;
import org.junit.jupiter.api.Test;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The SRBM's accuracy IS the solver: the round is unguided after burnout, so these tests fire
 * full solve→fly strikes and assert the arc lands within the hit radius — across ranges,
 * azimuths, and uphill/downhill targets — plus the out-of-envelope rejections.
 */
class BallisticSolverTest {

    private static final double GROUND = 64.0;

    private final BallisticConfig config = BallisticConfig.defaults();
    private final Vec3 launch = new Vec3(0, GROUND + 1, 0);

    /** Fly the solved arc against {@code terrain} and return the terminal missile. */
    private BallisticMissile fly(Vec3 target, TerrainSampler terrain) {
        Optional<BallisticSolver.Solution> sol = BallisticSolver.solve(launch, target, config);
        assertTrue(sol.isPresent(), "no fire solution for target " + target);
        BallisticMissile missile = new BallisticMissile(config, WarheadRegistry.defaultWarhead(),
                terrain, target, sol.get().loftRad(), sol.get().azimuthRad(), launch);
        for (int i = 0; i < 80 * 120 && !missile.status().isTerminal(); i++) {
            missile.step(BallisticSolver.DT);
        }
        return missile;
    }

    @Test
    void hitsAcrossRangesAndAzimuths() {
        double[] ranges = {150, 400, 800, 1300};
        double[] azimuthsDeg = {0, 73, 191, 285};
        for (double range : ranges) {
            for (double azDeg : azimuthsDeg) {
                double az = Math.toRadians(azDeg);
                Vec3 target = new Vec3(range * Math.sin(az), GROUND, range * Math.cos(az));
                BallisticMissile missile = fly(target, new FlatTerrain(GROUND));
                assertTrue(missile.status() == FlightStatus.HIT,
                        "range " + range + " az " + azDeg + " -> " + missile.status());
                double miss = missile.impactPoint().distance(target);
                assertTrue(miss <= config.hitRadius(),
                        "range " + range + " az " + azDeg + " missed by " + miss);
            }
        }
    }

    @Test
    void uphillAndDownhillTargetsHit() {
        TerrainSampler uphill = (x, z) -> Math.hypot(x, z) < 300 ? GROUND : GROUND + 40;
        BallisticMissile up = fly(new Vec3(0, GROUND + 40, 600), uphill);
        assertTrue(up.status() == FlightStatus.HIT, "uphill -> " + up.status());

        TerrainSampler downhill = (x, z) -> Math.hypot(x, z) < 300 ? GROUND : GROUND - 40;
        BallisticMissile down = fly(new Vec3(0, GROUND - 40, 600), downhill);
        assertTrue(down.status() == FlightStatus.HIT, "downhill -> " + down.status());
    }

    /** The artillery branch: flat, fast arcs that still land on the mark — and visibly LOWER. */
    @Test
    void flatBranchHitsAndFliesLowerThanTheLoftedBranch() {
        BallisticConfig artillery = BallisticConfig.builder()
                .boostAccel(100).burnTime(1.4).ejectSpeed(20).railLaunch(true)
                .dragCoeff(0.00005).minLoftDeg(8).maxLoftDeg(44)
                .hitRadius(4).maxFlightTime(30).build();
        for (double range : new double[]{250, 400, 550}) {
            Vec3 target = new Vec3(range, GROUND, 0);
            BallisticSolver.Solution flat = BallisticSolver.solveFlat(launch, target, artillery)
                    .orElseThrow(() -> new AssertionError("no flat solution at " + range));
            BallisticMissile rocket = new BallisticMissile(artillery, WarheadRegistry.defaultWarhead(),
                    new FlatTerrain(GROUND), target, flat.loftRad(), flat.azimuthRad(), launch);
            for (int i = 0; i < 80 * 60 && !rocket.status().isTerminal(); i++) {
                rocket.step(BallisticSolver.DT);
            }
            assertTrue(rocket.status() == FlightStatus.HIT, "range " + range + " -> " + rocket.status());
            assertTrue(flat.loftRad() <= Math.toRadians(45.0001), "flat branch must stay under 45°");
        }
        // Same config, same range: the flat solve flies far lower than the lofted solve.
        Vec3 target = new Vec3(400, GROUND, 0);
        double flatApogee = BallisticSolver.solveFlat(launch, target, artillery).orElseThrow().apogee();
        double loftedApogee = BallisticSolver.solve(launch, target,
                BallisticConfig.builder().boostAccel(100).burnTime(1.4).pitchOverStart(0.15).ejectSpeed(12)
                        .dragCoeff(0.00005).minLoftDeg(45).maxLoftDeg(89)
                        .hitRadius(4).maxFlightTime(60).build()).orElseThrow().apogee();
        assertTrue(flatApogee < loftedApogee * 0.6,
                "flat " + flatApogee + " should fly far under lofted " + loftedApogee);
    }

    /** The reduced charge: a shorter burn pulls the minimum range in for close fire missions. */
    @Test
    void reducedChargeReachesInsideTheFullChargeMinimum() {
        BallisticConfig full = BallisticConfig.builder()
                .boostAccel(105).burnTime(2.0).ejectSpeed(25).railLaunch(true)
                .dragCoeff(0.00003).minLoftDeg(6).maxLoftDeg(44)
                .hitRadius(4).maxFlightTime(45).build();
        Vec3 close = new Vec3(105, GROUND, 0);
        assertTrue(BallisticSolver.solveFlat(launch, close, full).isEmpty(),
                "full charge cannot shoot this close");
        BallisticConfig reduced = full.withBurnTime(full.burnTime() * 0.35);
        BallisticSolver.Solution sol = BallisticSolver.solveFlat(launch, close, reduced)
                .orElseThrow(() -> new AssertionError("reduced charge should reach 105"));
        BallisticMissile rocket = new BallisticMissile(reduced, WarheadRegistry.defaultWarhead(),
                new FlatTerrain(GROUND), close, sol.loftRad(), sol.azimuthRad(), launch);
        for (int i = 0; i < 80 * 60 && !rocket.status().isTerminal(); i++) {
            rocket.step(BallisticSolver.DT);
        }
        assertTrue(rocket.status() == FlightStatus.HIT, "reduced charge -> " + rocket.status());
    }

    /** High-angle (plunging) fire: the lofted band of a reduced charge drops onto a close target. */
    @Test
    void highAngleFireDropsOnACloseTarget() {
        BallisticConfig highAngle = BallisticConfig.builder()
                .boostAccel(105).burnTime(2.0 * 0.35).ejectSpeed(25).railLaunch(true)
                .dragCoeff(0.00003).minLoftDeg(46).maxLoftDeg(84)
                .hitRadius(4).maxFlightTime(45).build();
        Vec3 close = new Vec3(105, GROUND, 0);
        BallisticSolver.Solution sol = BallisticSolver.solve(launch, close, highAngle)
                .orElseThrow(() -> new AssertionError("high-angle should reach 105"));
        assertTrue(sol.loftRad() > Math.toRadians(45), "plunging fire lofts above 45°");
        assertTrue(sol.apogee() > GROUND + 60, "a visible arc, not a flat hop: apogee " + sol.apogee());
        BallisticMissile rocket = new BallisticMissile(highAngle, WarheadRegistry.defaultWarhead(),
                new FlatTerrain(GROUND), close, sol.loftRad(), sol.azimuthRad(), launch);
        for (int i = 0; i < 80 * 60 && !rocket.status().isTerminal(); i++) {
            rocket.step(BallisticSolver.DT);
        }
        assertTrue(rocket.status() == FlightStatus.HIT, "high-angle -> " + rocket.status());
    }

    @Test
    void flatBranchRejectsOutsideItsEnvelope() {
        BallisticConfig artillery = BallisticConfig.builder()
                .boostAccel(100).burnTime(1.4).ejectSpeed(20).railLaunch(true)
                .dragCoeff(0.00005).minLoftDeg(8).maxLoftDeg(44)
                .hitRadius(4).maxFlightTime(30).build();
        assertTrue(BallisticSolver.solveFlat(launch, new Vec3(5000, GROUND, 0), artillery).isEmpty(),
                "far beyond maximum range");
        assertTrue(BallisticSolver.solveFlat(launch, new Vec3(20, GROUND, 0), artillery).isEmpty(),
                "inside the minimum range of the flattest shot");
    }

    @Test
    void beyondMaximumRangeIsRejected() {
        Optional<BallisticSolver.Solution> sol =
                BallisticSolver.solve(launch, new Vec3(5000, GROUND, 0), config);
        assertTrue(sol.isEmpty(), "a 5000-block shot should be out of range");
    }

    @Test
    void insideMinimumRangeIsRejected() {
        Optional<BallisticSolver.Solution> sol =
                BallisticSolver.solve(launch, new Vec3(5, GROUND, 0), config);
        assertTrue(sol.isEmpty(), "a 5-block shot should be inside minimum range");
    }

    @Test
    void reentryIsSteepOnTheLoftedBranch() {
        BallisticMissile missile = fly(new Vec3(300, GROUND, 0), new FlatTerrain(GROUND));
        assertTrue(missile.status() == FlightStatus.HIT);
        Vec3 v = missile.state().velocity();
        double angleDeg = Math.toDegrees(Math.asin(-v.y() / v.length()));
        assertTrue(angleDeg > 55, "reentry angle " + angleDeg + "° — expected a steep lofted arc");
    }

    @Test
    void shorterRangeLoftsHigher() {
        BallisticSolver.Solution near = BallisticSolver.solve(launch, new Vec3(300, GROUND, 0), config).orElseThrow();
        BallisticSolver.Solution far = BallisticSolver.solve(launch, new Vec3(1300, GROUND, 0), config).orElseThrow();
        assertTrue(near.loftRad() > far.loftRad(), "near shot should be steeper");
        assertTrue(near.apogee() > GROUND + 100, "even the near shot should arc high");
    }
}
