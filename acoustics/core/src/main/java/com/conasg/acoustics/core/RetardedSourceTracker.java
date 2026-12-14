package com.conasg.acoustics.core;

/**
 * Reusable 64-tick retarded-time moving-source solver for fast airborne emitters (missiles, drones,
 * aircraft, shells).
 *
 * <p>Solves the retarded-time equation {@code t_emit = now - |L - P(t_emit)| / c} in 2 fixed-point
 * iterations, computes exact acoustic Doppler pitch shift, and supports post-death history buffer
 * draining with seamless blast-arrival handoff so incoming engine audio never cuts out prematurely
 * before the shockwave reaches the listener.
 */
public final class RetardedSourceTracker {

    /** Power-of-two ring buffer capacity (64 ticks = 3.2 s = ~1,097 blocks propagation delay). */
    public static final int HISTORY_SIZE = 64;
    private static final int HISTORY_MASK = HISTORY_SIZE - 1;

    public static final float MIN_DOPPLER_PITCH = 0.50f;
    public static final float MAX_DOPPLER_PITCH = 2.00f;

    /** Raw recorded emitter state at one simulation tick. */
    public record Sample(
            int tick,
            double x,
            double y,
            double z,
            double vx,
            double vy,
            double vz) {
    }

    /**
     * Solved retarded acoustic state arriving at the listener at {@code nowTick}.
     *
     * @param valid             false if no samples exist yet
     * @param drained           true once the final emitted sample has arrived or a blast handoff occurred
     * @param emittedTick       solved retarded emission time (in ticks)
     * @param delaySeconds      propagation lag {@code (nowTick - emittedTick) / 20.0}
     * @param x                 retarded apparent world X
     * @param y                 retarded apparent world Y
     * @param z                 retarded apparent world Z
     * @param vx                emitter velocity X at emission time (blocks/s)
     * @param vy                emitter velocity Y at emission time (blocks/s)
     * @param vz                emitter velocity Z at emission time (blocks/s)
     * @param distanceBlocks    distance from retarded emission position to listener
     * @param radialSpeedBlocksPerSec radial velocity toward listener (positive = approaching)
     * @param dopplerPitch      clamped acoustic Doppler pitch ratio {@code c / (c - v_radial)}
     */
    public record RetardedState(
            boolean valid,
            boolean drained,
            double emittedTick,
            double delaySeconds,
            double x,
            double y,
            double z,
            double vx,
            double vy,
            double vz,
            double distanceBlocks,
            double radialSpeedBlocksPerSec,
            float dopplerPitch) {

        public static final RetardedState EMPTY = new RetardedState(
                false, true, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0, 1.0f);
    }

    private final Sample[] ring = new Sample[HISTORY_SIZE];
    private int count;
    private int earliestTick = Integer.MAX_VALUE;
    private int latestTick = Integer.MIN_VALUE;
    private int deathTick = -1;
    private double deathX;
    private double deathY;
    private double deathZ;
    private volatile boolean blastHandoffTriggered;

    /**
     * Records a live emitter position and velocity (in blocks/s) at simulation {@code tick}.
     */
    public void recordSample(
            int tick,
            double x, double y, double z,
            double vxBlocksPerSec, double vyBlocksPerSec, double vzBlocksPerSec) {
        Sample s = new Sample(tick, x, y, z, vxBlocksPerSec, vyBlocksPerSec, vzBlocksPerSec);
        ring[tick & HISTORY_MASK] = s;
        if (count == 0) {
            earliestTick = tick;
        }
        latestTick = Math.max(latestTick, tick);
        earliestTick = Math.max(earliestTick, latestTick - (HISTORY_SIZE - 1));
        count = Math.min(HISTORY_SIZE, count + 1);
    }

    /**
     * Marks the source as destroyed/impacted at its last recorded position so subsequent
     * {@link #solve} calls drain the remaining in-flight acoustic tail smoothly.
     */
    public void markSourceStopped(int stopTick) {
        if (deathTick >= 0 || count == 0) {
            return;
        }
        Sample last = ring[latestTick & HISTORY_MASK];
        if (last == null) {
            return;
        }
        deathTick = Math.min(stopTick, latestTick);
        deathX = last.x();
        deathY = last.y();
        deathZ = last.z();
    }

    /**
     * Notifies this tracker that an explosion shockwave arrived from {@code (bx, by, bz)}.
     * If the source has stopped within {@code handoffRadiusBlocks} of that impact, triggers an
     * immediate clean handoff ({@link RetardedState#drained()} becomes {@code true}).
     */
    public boolean notifyBlastArrival(double bx, double by, double bz, double handoffRadiusBlocks) {
        if (deathTick < 0) {
            return false;
        }
        double dx = bx - deathX;
        double dy = by - deathY;
        double dz = bz - deathZ;
        if (dx * dx + dy * dy + dz * dz <= handoffRadiusBlocks * handoffRadiusBlocks) {
            blastHandoffTriggered = true;
            return true;
        }
        return false;
    }

    public boolean isStopped() {
        return deathTick >= 0;
    }

    public boolean isBlastHandoffTriggered() {
        return blastHandoffTriggered;
    }

    public int sampleCount() {
        return count;
    }

    /**
     * Solves {@code t_emit = nowTick - |L - P(t_emit)| / c} in 2 fixed-point iterations and
     * returns the retarded apparent position, propagation delay, and Doppler pitch shift.
     */
    public RetardedState solve(int nowTick, double listenerX, double listenerY, double listenerZ) {
        if (count == 0) {
            return RetardedState.EMPTY;
        }
        if (blastHandoffTriggered) {
            Sample last = ring[latestTick & HISTORY_MASK];
            return new RetardedState(
                    true, true, latestTick, 0.0,
                    last.x(), last.y(), last.z(),
                    last.vx(), last.vy(), last.vz(),
                    dist3(last.x(), last.y(), last.z(), listenerX, listenerY, listenerZ),
                    0.0, 1.0f);
        }

        // Fixed-point solve for t_emit = nowTick - dist(P(t_emit), L) / BLOCKS_PER_TICK (2 iterations)
        double tEmit = Math.min(nowTick, latestTick);
        double[] interp = new double[6];
        for (int iter = 0; iter < 2; iter++) {
            sampleInterpolated(clamp(tEmit, earliestTick, latestTick), interp);
            double d = dist3(interp[0], interp[1], interp[2], listenerX, listenerY, listenerZ);
            tEmit = nowTick - (d / AcousticPhysics.BLOCKS_PER_TICK);
        }

        // If the source died and the acoustic wavefront of its final tick has now reached us, drain complete
        if (deathTick >= 0 && tEmit > deathTick) {
            sampleInterpolated(deathTick, interp);
            double d = dist3(interp[0], interp[1], interp[2], listenerX, listenerY, listenerZ);
            return new RetardedState(
                    true, true, deathTick, Math.max(0.0, (nowTick - deathTick) / AcousticPhysics.TICKS_PER_SECOND),
                    interp[0], interp[1], interp[2],
                    interp[3], interp[4], interp[5],
                    d, 0.0, 1.0f);
        }

        double clampedTEmit = clamp(tEmit, earliestTick, latestTick);
        sampleInterpolated(clampedTEmit, interp);

        double sx = interp[0], sy = interp[1], sz = interp[2];
        double vx = interp[3], vy = interp[4], vz = interp[5];

        double dx = listenerX - sx;
        double dy = listenerY - sy;
        double dz = listenerZ - sz;
        double dist = Math.sqrt(dx * dx + dy * dy + dz * dz);

        double radialSpeed = 0.0;
        if (dist > 1e-4) {
            radialSpeed = (vx * dx + vy * dy + vz * dz) / dist;
        }
        // Clamp radial speed away from Mach 1 singularity to avoid infinite pitch
        double safeRadial = clamp(radialSpeed, -AcousticPhysics.SPEED_OF_SOUND * 0.9, AcousticPhysics.SPEED_OF_SOUND * 0.75);
        float dopplerPitch = (float) clamp(
                AcousticPhysics.SPEED_OF_SOUND / (AcousticPhysics.SPEED_OF_SOUND - safeRadial),
                MIN_DOPPLER_PITCH,
                MAX_DOPPLER_PITCH);

        double delaySec = Math.max(0.0, (nowTick - clampedTEmit) / AcousticPhysics.TICKS_PER_SECOND);
        return new RetardedState(
                true, false, clampedTEmit, delaySec,
                sx, sy, sz,
                vx, vy, vz,
                dist, radialSpeed, dopplerPitch);
    }

    private void sampleInterpolated(double tick, double[] out6) {
        int t0 = (int) Math.floor(tick);
        int t1 = Math.min(latestTick, t0 + 1);
        t0 = Math.max(earliestTick, Math.min(latestTick, t0));
        double frac = clamp(tick - t0, 0.0, 1.0);

        Sample s0 = ring[t0 & HISTORY_MASK];
        Sample s1 = ring[t1 & HISTORY_MASK];
        if (s0 == null && s1 == null) {
            s0 = ring[latestTick & HISTORY_MASK];
            s1 = s0;
        } else if (s0 == null) {
            s0 = s1;
        } else if (s1 == null) {
            s1 = s0;
        }

        out6[0] = s0.x() + (s1.x() - s0.x()) * frac;
        out6[1] = s0.y() + (s1.y() - s0.y()) * frac;
        out6[2] = s0.z() + (s1.z() - s0.z()) * frac;
        out6[3] = s0.vx() + (s1.vx() - s0.vx()) * frac;
        out6[4] = s0.vy() + (s1.vy() - s0.vy()) * frac;
        out6[5] = s0.vz() + (s1.vz() - s0.vz()) * frac;
    }

    private static double dist3(double x0, double y0, double z0, double x1, double y1, double z1) {
        double dx = x1 - x0;
        double dy = y1 - y0;
        double dz = z1 - z0;
        return Math.sqrt(dx * dx + dy * dy + dz * dz);
    }

    private static double clamp(double v, double lo, double hi) {
        return Math.max(lo, Math.min(hi, v));
    }
}
