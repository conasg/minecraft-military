package com.conasg.overpressure.core.sim;

import com.conasg.overpressure.core.math.BlockCoord;
import com.conasg.overpressure.core.math.Vec3;
import com.conasg.overpressure.core.physics.BlastPhysics;
import com.conasg.overpressure.core.spec.BlastSpec;
import com.conasg.overpressure.core.world.VoxelWorldView;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;

/**
 * Deterministic trajectory and ground-coating planners for specialized incendiary payloads:
 * <ul>
 *   <li><b>White Phosphorus (WP):</b> High-drag slow-falling incandescent streamers arcing outward
 *       from an airburst and drifting lazily downward like real WP rain, trailing dense white smoke.</li>
 *   <li><b>Napalm:</b> Rapid simultaneous flash-splash coating exposed ground and surfaces all at once.</li>
 * </ul>
 */
public final class IncendiaryPlanner {

    /** A single burning white-phosphorus streamer falling slowly from an airburst. */
    public record WpStreamer(
            Vec3 origin,
            Vec3 initialVelocity,
            double dragPerSecond,
            double terminalFallSpeed,
            Vec3 windDriftPerSecond,
            int lifetimeTicks) {

        /** Analytical position of this streamer at {@code ageSeconds} after burst. */
        public Vec3 positionAt(double ageSeconds) {
            double k = Math.max(0.05, dragPerSecond);
            double exp = Math.exp(-k * ageSeconds);
            double horizFactor = (1.0 - exp) / k;

            double x = origin.x() + initialVelocity.x() * horizFactor + windDriftPerSecond.x() * ageSeconds;
            double z = origin.z() + initialVelocity.z() * horizFactor + windDriftPerSecond.z() * ageSeconds;

            // Vertical motion transitions rapidly from initial radial kick to lazy terminal fall speed
            double vy0 = initialVelocity.y();
            double vt = -Math.abs(terminalFallSpeed);
            double y = origin.y() + vt * ageSeconds + (vy0 - vt) * horizFactor;
            return new Vec3(x, y, z);
        }
    }

    /** A surface position coated simultaneously by a napalm flash-splash. */
    public record NapalmSplashHit(BlockCoord fireAirPos, int delayTicks) {}

    private IncendiaryPlanner() {}

    /**
     * Generates deterministic slow-falling white-phosphorus streamers scaled to yield.
     */
    public static List<WpStreamer> planWhitePhosphorusRain(BlastSpec spec, Vec3 windDriftPerSecond) {
        double cbrtW = spec.cubeRootMass();
        int count = Math.max(18, Math.min(140, (int) Math.round(14.0 * cbrtW)));
        Random rng = new Random(spec.seed() ^ 0x5750_FA11L);

        // Spread speed scales smoothly with cube-root mass and worldScale
        double baseRadialSpeed = Math.min(36.0, (7.0 + 3.2 * cbrtW) * spec.worldScale());
        List<WpStreamer> streamers = new ArrayList<>(count);

        for (int i = 0; i < count; i++) {
            double azimuth = (2.0 * Math.PI * i) / count + (rng.nextDouble() - 0.5) * 0.25;
            // Slightly upward-to-horizontal initial burst so streamers arc gracefully before raining down
            double elev = -0.15 + rng.nextDouble() * 0.65;
            double speed = baseRadialSpeed * (0.45 + 0.70 * rng.nextDouble());

            double cosE = Math.cos(elev);
            Vec3 vel = new Vec3(
                    Math.cos(azimuth) * cosE * speed,
                    Math.sin(elev) * speed,
                    Math.sin(azimuth) * cosE * speed
            );

            double drag = 0.85 + rng.nextDouble() * 0.45;
            double terminalFall = 2.6 + rng.nextDouble() * 1.6; // ~2.6..4.2 blocks/sec lazy burning rain
            int lifeTicks = 140 + rng.nextInt(120); // 7..13 seconds of glowing descent

            streamers.add(new WpStreamer(spec.origin(), vel, drag, terminalFall, windDriftPerSecond, lifeTicks));
        }
        return streamers;
    }

    /**
     * Plans a simultaneous napalm flash-fire splash over exposed ground/surfaces within the thermal radius.
     */
    public static List<NapalmSplashHit> planNapalmFlashSplash(VoxelWorldView world, BlastSpec spec) {
        double maxR = Math.min(
                spec.maxEffectRadiusBlocks() * 0.6,
                Math.max(5.0, BlastPhysics.fireballRadiusBlocks(spec) * 2.8)
        );
        int probes = Math.max(64, Math.min(900, (int) Math.round(maxR * maxR * 1.4)));
        Random rng = new Random(spec.seed() ^ 0x4E41_5041L);

        Set<BlockCoord> seen = new HashSet<>();
        List<NapalmSplashHit> hits = new ArrayList<>();
        Vec3 origin = spec.origin();

        for (int i = 0; i < probes; i++) {
            double angle = rng.nextDouble() * 2.0 * Math.PI;
            double r = maxR * Math.sqrt(rng.nextDouble());
            int x = (int) Math.floor(origin.x() + Math.cos(angle) * r);
            int z = (int) Math.floor(origin.z() + Math.sin(angle) * r);

            // Find the first solid ground/roof surface below origin + modest splash arc height
            int startY = Math.min(world.maxY() - 1, (int) Math.floor(origin.y() + Math.min(10.0, maxR * 0.4)));
            int endY = Math.max(world.minY() + 1, (int) Math.floor(origin.y() - Math.min(14.0, maxR * 0.6)));
            for (int y = startY; y >= endY; y--) {
                if (!world.isLoaded(x, y, z)) {
                    break;
                }
                if (world.get(x, y, z).solid() && !world.get(x, y + 1, z).solid()) {
                    BlockCoord airAbove = new BlockCoord(x, y + 1, z);
                    // Only coat surfaces reachable without punching through thick bunker roofs/walls
                    if (seen.add(airAbove) && CraterRaytracer.hasOpticalLineOfSight(
                            world, origin.add(0, 1.5, 0), airAbove.center())) {
                        // Fast flash spread (~2..8 ticks across the whole splash radius -> erupts all at once!)
                        int delay = (int) Math.min(10, Math.round(r / Math.max(4.0, maxR * 0.25)));
                        hits.add(new NapalmSplashHit(airAbove, delay));
                    }
                    break;
                }
            }
        }
        return hits;
    }
}
