package com.conasg.overpressure.core.sim;

import com.conasg.overpressure.core.math.BlockCoord;
import com.conasg.overpressure.core.math.Vec3;
import com.conasg.overpressure.core.physics.BlastPhysics;
import com.conasg.overpressure.core.spec.BlastSpec;
import com.conasg.overpressure.core.spec.BurstGeometry;
import com.conasg.overpressure.core.world.VoxelWorldView;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;

/**
 * Deterministic trajectory and ground-coating planners for specialized incendiary payloads:
 * <ul>
 *   <li><b>Magnesium Thermite:</b> High-drag slow-falling incandescent streamers arcing outward
 *       from an airburst and drifting lazily downward like the rain from real incendiary rockets, trailing white smoke.</li>
 *   <li><b>Napalm:</b> Rapid simultaneous flash-splash coating exposed ground and surfaces all at once.</li>
 * </ul>
 */
public final class IncendiaryPlanner {

    /** Up to this height above the ground, a burst throws its pieces out in arcs instead of raining them down. */
    private static final double LOW = 6.0;
    /** What pulls the pieces of a low burst down, in blocks per second squared. */
    private static final double PULL = 13.0;

    /**
     * One burning piece of magnesium thermite.
     *
     * @param lifetimeTicks how long it burns in the air at most
     * @param burnTicks     how long it burns where it comes down
     */
    public record ThermiteStreamer(
            Vec3 origin,
            Vec3 initialVelocity,
            double dragPerSecond,
            double terminalFallSpeed,
            Vec3 windDriftPerSecond,
            int lifetimeTicks,
            int burnTicks) {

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

    /** Whether this burst rains slowly from high up, rather than throwing its pieces out over the ground. */
    public static boolean rains(BlastSpec spec) {
        return spec.burstGeometry() instanceof BurstGeometry.Airburst(double height) && height > LOW;
    }

    /** The pieces of any magnesium thermite burst, the same on the server and in every game. */
    public static List<ThermiteStreamer> planThermite(BlastSpec spec) {
        double windX = (((spec.seed() & 0xFF) / 255.0) - 0.5) * 1.6;
        double windZ = ((((spec.seed() >> 8) & 0xFF) / 255.0) - 0.5) * 1.6;
        return rains(spec) ? planThermiteRain(spec, new Vec3(windX, 0.0, windZ)) : planThermiteFountain(spec);
    }

    /** A shell bursting on the ground: heavy pieces fly up and out in arcs, slowing quickly as they burn. */
    static List<ThermiteStreamer> planThermiteFountain(BlastSpec spec) {
        double cbrtW = spec.cubeRootMass();
        int count = Math.max(14, Math.min(60, (int) Math.round(8.0 + 17.0 * cbrtW)));
        double fastest = Math.min(40.0, (11.0 + 9.5 * cbrtW) * spec.worldScale() / BlastSpec.DEFAULT_WORLD_SCALE);
        Random rng = new Random(spec.seed() ^ 0x5750_F0A7L);
        Vec3 from = spec.origin().add(0, 0.4, 0);
        List<ThermiteStreamer> pieces = new ArrayList<>(count);
        for (int i = 0; i < count; i++) {
            double azimuth = 2.0 * Math.PI * (i + rng.nextDouble()) / count;
            double raised = 0.20 + 1.05 * rng.nextDouble();
            double speed = fastest * (0.35 + 0.65 * Math.sqrt(rng.nextDouble()));
            double drag = 0.7 + 0.5 * rng.nextDouble();
            Vec3 way = new Vec3(Math.cos(azimuth) * Math.cos(raised), Math.sin(raised), Math.sin(azimuth) * Math.cos(raised));
            pieces.add(new ThermiteStreamer(from, way.scale(speed), drag, PULL / drag, Vec3.ZERO, 400, 300 + rng.nextInt(500)));
        }
        return pieces;
    }

    /** How close to a low burst everybody in the open is showered with it. */
    public static double splashBlocks(BlastSpec spec) {
        return Math.max(2.8, Math.min(7.2, 1.6 + 2.4 * spec.cubeRootMass()));
    }

    /**
     * Generates deterministic slow-falling magnesium-thermite streamers scaled to yield.
     */
    public static List<ThermiteStreamer> planThermiteRain(BlastSpec spec, Vec3 windDriftPerSecond) {
        double cbrtW = spec.cubeRootMass();
        int count = Math.max(40, Math.min(160, (int) Math.round(20.0 + 50.0 * cbrtW)));
        Random rng = new Random(spec.seed() ^ 0x5750_FA11L);

        // Spread speed scales smoothly with cube-root mass and worldScale
        double baseRadialSpeed = Math.min(36.0, (8.0 + 10.0 * cbrtW) * spec.worldScale() / BlastSpec.DEFAULT_WORLD_SCALE);
        List<ThermiteStreamer> streamers = new ArrayList<>(count);

        for (int i = 0; i < count; i++) {
            double azimuth = (2.0 * Math.PI * i) / count + (rng.nextDouble() - 0.5) * 0.25;
            // Slightly upward-to-horizontal initial burst so streamers arc gracefully before raining down
            double elev = -0.15 + rng.nextDouble() * 0.65;
            double speed = baseRadialSpeed * Math.sqrt(0.02 + 0.98 * rng.nextDouble());

            double cosE = Math.cos(elev);
            Vec3 vel = new Vec3(
                    Math.cos(azimuth) * cosE * speed,
                    Math.sin(elev) * speed,
                    Math.sin(azimuth) * cosE * speed
            );

            double drag = 0.85 + rng.nextDouble() * 0.45;
            double terminalFall = 3.4 + rng.nextDouble() * 2.0;
            // Most of them reach the ground. The smallest twinkle out on the way
            int lifeTicks = rng.nextInt(5) == 0 ? 90 + rng.nextInt(120) : 340 + rng.nextInt(100);

            streamers.add(new ThermiteStreamer(spec.origin(), vel, drag, terminalFall, windDriftPerSecond, lifeTicks, 240 + rng.nextInt(460)));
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
