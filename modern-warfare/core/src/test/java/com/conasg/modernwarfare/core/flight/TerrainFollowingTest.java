package com.conasg.modernwarfare.core.flight;

import com.conasg.modernwarfare.core.MissileConfig;
import com.conasg.modernwarfare.core.math.Vec3;
import com.conasg.modernwarfare.core.sim.LaunchScenario;
import com.conasg.modernwarfare.core.terrain.SineHillsTerrain;
import com.conasg.modernwarfare.core.terrain.TerrainSampler;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Terrain following over rolling hills: the missile must crest ridges without clipping them
 * and still strike the target on the far side. We drive the controller by hand to sample the
 * ground clearance throughout the cruise phase.
 */
class TerrainFollowingTest {

    private static final double DT = 1.0 / 80.0;

    private final MissileConfig config = MissileConfig.defaults();
    private final TerrainSampler hills = new SineHillsTerrain(64.0, 6.0, 90.0);

    @Test
    void cruisesOverHillsWithoutClippingAndStrikes() {
        Vec3 launch = new Vec3(0, hills.groundHeight(0, 0) + 1, 0);
        Vec3 target = new Vec3(420, hills.groundHeight(420, 0), 0);
        FlightController fc = LaunchScenario.coldLaunch(launch, target, hills, config);

        double minCruiseClearance = Double.MAX_VALUE;
        int cruiseSamples = 0;
        int guard = 0;
        int maxGuard = (int) Math.ceil(config.maxFlightTime() / DT) + 16;
        while (!fc.status().isTerminal() && guard++ < maxGuard) {
            fc.step(DT);
            if (fc.currentPhaseName().equals("TerrainFollowingCruise")) {
                Vec3 p = fc.state().position();
                double clearance = p.y() - hills.groundHeight(p.x(), p.z());
                minCruiseClearance = Math.min(minCruiseClearance, clearance);
                cruiseSamples++;
            }
        }

        assertTrue(cruiseSamples > 0, "missile never reached the cruise phase: " + fc.status());
        assertTrue(minCruiseClearance > 0.5,
                "clipped terrain during cruise (min clearance=" + minCruiseClearance + ")");
        assertTrue(fc.status() == com.conasg.modernwarfare.core.FlightStatus.HIT,
                "expected HIT over hills, got " + fc.status()
                        + " at " + fc.impactPoint() + " (target " + target + ")");
    }

    @Test
    void firedFromOverAHillDoesNotDescendIntoIt() {
        // The reported case: a high plateau that drops to low ground beyond. Fired from over the
        // plateau, a single-point look-ahead samples the low far ground and commands a descent —
        // straight into the near hilltop. The max-over-the-window sampler must hold altitude over
        // the plateau and only follow the terrain down once past it. (No climbing needed — the
        // missile starts high; this isolates the descend-into-near-terrain bug from the climb limit.)
        TerrainSampler plateau = (x, z) -> {
            double base = 64.0;
            if (x <= 50.0) return base + 20.0;                  // high plateau
            if (x >= 80.0) return base;                          // low flats beyond
            return base + 20.0 * (80.0 - x) / 30.0;              // gentle ramp down
        };
        Vec3 launch = new Vec3(0, 85, 0);                        // on the plateau (ground 84)
        Vec3 target = new Vec3(180, 64, 0);                      // far, on the low flats
        FlightController fc = LaunchScenario.coldLaunch(launch, target, plateau, config);

        double minCruiseClearance = Double.MAX_VALUE;
        int guard = 0;
        int maxGuard = (int) Math.ceil(config.maxFlightTime() / DT) + 16;
        while (!fc.status().isTerminal() && guard++ < maxGuard) {
            fc.step(DT);
            if (fc.currentPhaseName().equals("TerrainFollowingCruise")) {
                Vec3 p = fc.state().position();
                minCruiseClearance = Math.min(minCruiseClearance, p.y() - plateau.groundHeight(p.x(), p.z()));
            }
        }

        assertTrue(minCruiseClearance > 0.5,
                "descended into the hill during cruise (min clearance=" + minCruiseClearance + ")");
        assertTrue(fc.status() == com.conasg.modernwarfare.core.FlightStatus.HIT,
                "expected HIT beyond the hill, got " + fc.status() + " at " + fc.impactPoint());
    }

    @Test
    void clearsAHillMaskingTheTargetInTheTerminalPhase() {
        // A climbable hill sits right in front of the target, inside the terminal range. A pop-up
        // that only climbs to the dive perch (and then pure-pursues) would fly the dive line into
        // the hill; the terrain-clearing pop-up must overfly it and commit to the dive past it.
        TerrainSampler masking = (x, z) -> {
            double base = 64.0;
            double d = Math.abs(x - 160.0);
            double bump = d < 30.0 ? 24.0 * (1.0 - d / 30.0) : 0.0; // peak 88 at x=160, spans 130..190
            return base + bump;
        };
        Vec3 launch = new Vec3(0, 65, 0);
        Vec3 target = new Vec3(200, 64, 0); // on flat ground just past the hill (hill within terminal range)
        FlightController fc = LaunchScenario.coldLaunch(launch, target, masking, config);

        int guard = 0;
        int maxGuard = (int) Math.ceil(config.maxFlightTime() / DT) + 16;
        while (!fc.status().isTerminal() && guard++ < maxGuard) {
            fc.step(DT);
        }

        assertTrue(fc.status() == com.conasg.modernwarfare.core.FlightStatus.HIT,
                "expected HIT past the masking hill, got " + fc.status() + " at " + fc.impactPoint());
        assertTrue(fc.impactPoint().distance(target) <= config.hitRadius() + 1e-6,
                "impact should be on the target, not the hill: " + fc.impactPoint());
    }

    @Test
    void glidesSmoothlyAlongJaggedCoastlineWithoutJerking() {
        // Jagged coastline: narrow rocky headlands (+12 blocks, 4 blocks wide) separated by
        // 16-block water coves from x=60..320. The smoothed terrain envelope must bridge the coves
        // smoothly instead of bobbing up and down over every sticky-out outcrop.
        TerrainSampler coastline = (x, z) -> {
            if (x < 60.0 || x > 320.0) {
                return 63.0;
            }
            double mod = (x - 60.0) % 20.0;
            return mod < 4.0 ? 75.0 : 63.0;
        };
        MissileConfig fastCruise = MissileConfig.builder()
                .gravity(20.0)
                .maxThrustAccel(36.0).dragCoeff(0.010)
                .aeroTurnCoeff(0.12).maxLateralG(10.0)
                .ejectSpeed(18.0).ignitionDelay(0.25)
                .clearanceHeight(4.0).tipOverTime(0.55)
                .acquisitionExitSpeed(36.0)
                .cruiseClearance(9.0).lookAhead(32.0)
                .maxClimbAngleRad(Math.toRadians(35))
                .maxDescentAngleRad(Math.toRadians(25))
                .terminalRange(85.0).popUpHeight(20.0).commitRange(22.0)
                .hitRadius(2.2).maxFlightTime(90.0)
                .build();

        Vec3 launch = new Vec3(0, 64, 0);
        Vec3 target = new Vec3(460, 63, 0);
        FlightController fc = LaunchScenario.coldLaunch(launch, target, coastline, fastCruise);

        double minCruiseClearance = Double.MAX_VALUE;
        double minCruiseYOverCoast = Double.MAX_VALUE;
        double maxCruiseYOverCoast = -Double.MAX_VALUE;
        int guard = 0;
        int maxGuard = (int) Math.ceil(fastCruise.maxFlightTime() / DT) + 16;
        while (!fc.status().isTerminal() && guard++ < maxGuard) {
            fc.step(DT);
            if (fc.currentPhaseName().equals("TerrainFollowingCruise")) {
                Vec3 p = fc.state().position();
                minCruiseClearance = Math.min(minCruiseClearance, p.y() - coastline.groundHeight(p.x(), p.z()));
                if (p.x() >= 100.0 && p.x() <= 290.0) {
                    minCruiseYOverCoast = Math.min(minCruiseYOverCoast, p.y());
                    maxCruiseYOverCoast = Math.max(maxCruiseYOverCoast, p.y());
                }
            }
        }

        double verticalBob = maxCruiseYOverCoast - minCruiseYOverCoast;
        assertTrue(minCruiseClearance > 3.0,
                "must clear jagged coastline outcrops cleanly, got minClearance=" + minCruiseClearance);
        assertTrue(verticalBob < 2.5,
                "missile should glide smoothly across coastal outcrops instead of porpoising (vertical bob="
                        + String.format("%.2f", verticalBob) + " blocks)");
        assertTrue(fc.status() == com.conasg.modernwarfare.core.FlightStatus.HIT,
                "expected HIT past jagged coastline, got " + fc.status());
    }

    @Test
    void swoopsOverFourSpikesAndAHilltopInOneSmoothArc() {
        // Four jagged coastal spikes followed by a taller hilltop, then flat ocean beyond.
        // The missile should swoop smoothly up across all four spikes and the hilltop in one
        // continuous arc (zero bobbing dips between spikes) and glide gracefully down the far side.
        TerrainSampler spikesAndHill = (x, z) -> {
            double base = 63.0;
            if (Math.abs(x - 120.0) <= 3.0) return base + 8.0;
            if (Math.abs(x - 142.0) <= 3.0) return base + 11.0;
            if (Math.abs(x - 164.0) <= 3.0) return base + 13.0;
            if (Math.abs(x - 186.0) <= 3.0) return base + 15.0;
            double dHill = Math.abs(x - 220.0);
            if (dHill < 28.0) return base + 22.0 * (1.0 - dHill / 28.0);
            return base;
        };
        MissileConfig fastCruise = MissileConfig.builder()
                .gravity(20.0)
                .maxThrustAccel(36.0).dragCoeff(0.010)
                .aeroTurnCoeff(0.12).maxLateralG(10.0)
                .ejectSpeed(18.0).ignitionDelay(0.25)
                .clearanceHeight(4.0).tipOverTime(0.55)
                .acquisitionExitSpeed(36.0)
                .cruiseClearance(9.0).lookAhead(32.0)
                .maxClimbAngleRad(Math.toRadians(35))
                .maxDescentAngleRad(Math.toRadians(25))
                .terminalRange(85.0).popUpHeight(20.0).commitRange(22.0)
                .hitRadius(2.2).maxFlightTime(90.0)
                .build();

        Vec3 launch = new Vec3(0, 64, 0);
        Vec3 target = new Vec3(520, 63, 0);
        FlightController fc = LaunchScenario.coldLaunch(launch, target, spikesAndHill, fastCruise);

        double minClearance = Double.MAX_VALUE;
        int pitchReversals = 0;
        int lastSign = 0;
        double prevPitch = 0.0;
        boolean hasPrevPitch = false;
        double maxPitchRateDegPerSec = 0.0;

        int guard = 0;
        int maxGuard = (int) Math.ceil(fastCruise.maxFlightTime() / DT) + 16;
        while (!fc.status().isTerminal() && guard++ < maxGuard) {
            fc.step(DT);
            if (fc.currentPhaseName().equals("TerrainFollowingCruise")) {
                Vec3 p = fc.state().position();
                minClearance = Math.min(minClearance, p.y() - spikesAndHill.groundHeight(p.x(), p.z()));
                if (p.x() >= 80.0 && p.x() <= 360.0) {
                    double pitch = fc.state().flightPathAngle();
                    if (hasPrevPitch) {
                        double rateDeg = Math.abs(Math.toDegrees(pitch - prevPitch)) / DT;
                        maxPitchRateDegPerSec = Math.max(maxPitchRateDegPerSec, rateDeg);
                    }
                    prevPitch = pitch;
                    hasPrevPitch = true;
                    int sign = pitch > Math.toRadians(1.0) ? 1 : (pitch < -Math.toRadians(1.0) ? -1 : 0);
                    if (sign != 0 && lastSign != 0 && sign != lastSign) {
                        pitchReversals++;
                    }
                    if (sign != 0) {
                        lastSign = sign;
                    }
                }
            }
        }

        assertTrue(minClearance > 3.0, "must clear all spikes and hilltop cleanly, got " + minClearance);
        assertTrue(pitchReversals <= 1,
                "should swoop up once and glide down once over 4 spikes + hilltop, got " + pitchReversals + " reversals");
        assertTrue(maxPitchRateDegPerSec < 35.0,
                "pitch transitions should feel silky, not jerky (max pitch rate="
                        + String.format("%.1f", maxPitchRateDegPerSec) + " deg/s)");
        assertTrue(fc.status() == com.conasg.modernwarfare.core.FlightStatus.HIT,
                "expected HIT past spikes and hilltop, got " + fc.status());
    }
}
