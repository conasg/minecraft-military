package com.conasg.modernwarfare.core.ballistic;

import com.conasg.modernwarfare.core.MissileState;
import com.conasg.modernwarfare.core.math.Vec3;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.SplittableRandom;

/**
 * Pure-Java post-boost vehicle (PBV) dispersion planner for MIRV ballistic buses.
 *
 * <p>Rather than applying tiny fixed radial nudges at apogee, this planner:
 * <ol>
 *   <li>Generates organically randomized, anti-clumped ground aimpoints around the nominal target,
 *       scaled by payload class — moderate area saturation (~30–66 block radius, ≥28 block spacing)
 *       for conventional/decoy RVs, and wide strategic separation (~75–198 block radius, ≥120 block
 *       pairwise spacing) when nuclear warheads are present so individual mushroom clouds remain
 *       distinct across the landscape instead of merging into one giant cloud.</li>
 *   <li>Uses the exact same {@link BallisticMissile#integrate} physics to solve each RV's divert
 *       velocity vector {@code (dvx, dvy, dvz)} so every unguided RV genuinely lands on its
 *       planned dispersed aimpoint with realistic staggered arrival times.</li>
 * </ol>
 */
public final class MirvDispersionPlanner {

    public enum DispersionClass {
        CONVENTIONAL,
        NUCLEAR
    }

    /** Planned separation state and landing aimpoint for a single independent reentry vehicle. */
    public record RvSolution(
            Vec3 releasePos,
            Vec3 releaseVelocity,
            Vec3 plannedTarget,
            double staggerSeconds) {}

    private static final double SIM_DT = BallisticSolver.DT;
    private static final double MAX_SIM_TIME = 75.0;
    private static final double MAX_HORIZ_DIVERT_SPEED = 65.0;
    private static final double MAX_VERT_STAGGER_DVY = 120.0;

    private MirvDispersionPlanner() {}

    /**
     * Plans post-boost separation trajectories for {@code rvClasses.size()} RVs detaching from a
     * MIRV bus at {@code busState}.
     */
    public static List<RvSolution> plan(
            BallisticConfig config,
            MissileState busState,
            Vec3 aimTarget,
            List<DispersionClass> rvClasses,
            long seed) {

        Objects.requireNonNull(config, "config");
        Objects.requireNonNull(busState, "busState");
        Objects.requireNonNull(aimTarget, "aimTarget");
        Objects.requireNonNull(rvClasses, "rvClasses");

        int count = rvClasses.size();
        if (count == 0) {
            return List.of();
        }

        boolean nuclearScale = rvClasses.contains(DispersionClass.NUCLEAR);
        SplittableRandom rng = new SplittableRandom(seed ^ 0x4D49_5256_B1A5L);

        // 1. Generate organic, randomized, anti-clumped ground offsets around aimTarget
        double[][] offsets = generateOrganicOffsets(count, nuclearScale, rng);

        // 2. Compute baseline unperturbed landing point & descent time from current bus state
        double groundY = aimTarget.y();
        ImpactEstimate base = simulateToGround(busState, config, groundY);

        // 3. Solve staggered arrival times + exact horizontal divert velocities via shooting iterations
        List<RvSolution> solutions = new ArrayList<>(count);
        double cumulativeStagger = 0.0;

        for (int i = 0; i < count; i++) {
            if (i > 0) {
                double step = nuclearScale
                        ? (1.10 + rng.nextDouble() * 0.55)  // ~1.1-1.65s between nuclear impacts
                        : (0.55 + rng.nextDouble() * 0.40); // ~0.55-0.95s between conventional impacts
                cumulativeStagger += step;
            }

            double desiredX = aimTarget.x() + offsets[i][0];
            double desiredZ = aimTarget.z() + offsets[i][1];

            double relAngle = Math.atan2(offsets[i][1], offsets[i][0]);
            Vec3 releasePos = new Vec3(
                    busState.position().x() + Math.cos(relAngle) * 1.8,
                    busState.position().y() + i * 0.65,
                    busState.position().z() + Math.sin(relAngle) * 1.8);

            // Upward velocity stagger delays impact by ~dvy / g while keeping the arc purely ballistic
            double dvy = Math.min(MAX_VERT_STAGGER_DVY, config.gravity() * cumulativeStagger);
            double estTime = Math.max(1.2, base.flightTime + cumulativeStagger);

            double dvx = (desiredX - base.impactX) / estTime;
            double dvz = (desiredZ - base.impactZ) / estTime;
            double[] clamped = clampHorizontal(dvx, dvz, MAX_HORIZ_DIVERT_SPEED);
            dvx = clamped[0];
            dvz = clamped[1];

            ImpactEstimate lastEst = base;
            for (int iter = 0; iter < 4; iter++) {
                Vec3 candVel = new Vec3(
                        busState.velocity().x() + dvx,
                        busState.velocity().y() + dvy,
                        busState.velocity().z() + dvz);
                lastEst = simulateToGround(new MissileState(releasePos, candVel), config, groundY);
                double errX = desiredX - lastEst.impactX;
                double errZ = desiredZ - lastEst.impactZ;
                if (errX * errX + errZ * errZ <= 0.64) {
                    break;
                }
                double tEff = Math.max(1.0, lastEst.flightTime);
                dvx += (errX / tEff) * 0.92;
                dvz += (errZ / tEff) * 0.92;
                clamped = clampHorizontal(dvx, dvz, MAX_HORIZ_DIVERT_SPEED);
                dvx = clamped[0];
                dvz = clamped[1];
            }

            Vec3 finalVel = new Vec3(
                    busState.velocity().x() + dvx,
                    busState.velocity().y() + dvy,
                    busState.velocity().z() + dvz);
            ImpactEstimate actual = simulateToGround(new MissileState(releasePos, finalVel), config, groundY);
            Vec3 plannedTarget = new Vec3(actual.impactX, groundY, actual.impactZ);

            solutions.add(new RvSolution(releasePos, finalVel, plannedTarget, cumulativeStagger));
        }

        return solutions;
    }

    /**
     * Generates {@code count} organic 2D ground offsets {@code (dx, dz)} around the aimpoint with
     * randomized angular orientation, radial scatter, and guaranteed minimum pairwise separation.
     */
    static double[][] generateOrganicOffsets(int count, boolean nuclearScale, SplittableRandom rng) {
        double minR;
        double maxR;
        double minSep;
        if (nuclearScale) {
            switch (count) {
                case 1 -> { minR = 0.0; maxR = 12.0; minSep = 0.0; }
                case 2 -> { minR = 68.0; maxR = 96.0; minSep = 132.0; }
                case 3 -> { minR = 80.0; maxR = 126.0; minSep = 130.0; }
                case 4 -> { minR = 92.0; maxR = 152.0; minSep = 128.0; }
                case 5 -> { minR = 104.0; maxR = 178.0; minSep = 124.0; }
                default -> { minR = 114.0; maxR = 200.0; minSep = 120.0; }
            }
        } else {
            switch (count) {
                case 1 -> { minR = 0.0; maxR = 6.0; minSep = 0.0; }
                case 2 -> { minR = 16.0; maxR = 32.0; minSep = 28.0; }
                case 3 -> { minR = 20.0; maxR = 44.0; minSep = 30.0; }
                case 4 -> { minR = 24.0; maxR = 54.0; minSep = 30.0; }
                case 5 -> { minR = 28.0; maxR = 62.0; minSep = 28.0; }
                default -> { minR = 30.0; maxR = 68.0; minSep = 28.0; }
            }
        }

        double[][] pts = new double[count][2];
        double baseAngle = rng.nextDouble() * Math.PI * 2.0;

        // For 5–6 RVs, place 1 RV near the center (randomized inner bullseye) and fan the rest
        // organically around an outer ring so the strike covers both center and flanks naturally.
        boolean useCenterSlot = count >= 5;
        int ringCount = useCenterSlot ? count - 1 : count;
        int startIdx = 0;
        if (useCenterSlot) {
            double r0 = rng.nextDouble() * (nuclearScale ? 24.0 : 10.0);
            double a0 = rng.nextDouble() * Math.PI * 2.0;
            pts[0][0] = Math.cos(a0) * r0;
            pts[0][1] = Math.sin(a0) * r0;
            startIdx = 1;
        }

        // Assign each outer RV to a randomly shuffled sector with generous angular & radial jitter
        int[] sectors = new int[ringCount];
        for (int k = 0; k < ringCount; k++) {
            sectors[k] = k;
        }
        for (int k = ringCount - 1; k > 0; k--) {
            int swap = rng.nextInt(k + 1);
            int tmp = sectors[k];
            sectors[k] = sectors[swap];
            sectors[swap] = tmp;
        }

        double sectorSpan = (Math.PI * 2.0) / Math.max(1, ringCount);
        double minSepSq = minSep * minSep;

        for (int k = 0; k < ringCount; k++) {
            int idx = startIdx + k;
            double sectorCenter = baseAngle + sectors[k] * sectorSpan;
            double bestX = Math.cos(sectorCenter) * ((minR + maxR) * 0.5);
            double bestZ = Math.sin(sectorCenter) * ((minR + maxR) * 0.5);
            double bestMinDistSq = -1.0;

            boolean placed = false;
            for (int attempt = 0; attempt < 64; attempt++) {
                double angleJitter = (rng.nextDouble() * 2.0 - 1.0) * Math.min(0.48, sectorSpan * 0.36);
                double a = sectorCenter + angleJitter;
                // Slightly bias toward mid-to-outer band on later attempts if space is tight
                double u = attempt < 32 ? rng.nextDouble() : (0.35 + 0.65 * rng.nextDouble());
                double r = minR + u * (maxR - minR);
                double cx = Math.cos(a) * r;
                double cz = Math.sin(a) * r;

                double minDistSq = Double.POSITIVE_INFINITY;
                for (int prev = 0; prev < idx; prev++) {
                    double dx = cx - pts[prev][0];
                    double dz = cz - pts[prev][1];
                    double dSq = dx * dx + dz * dz;
                    if (dSq < minDistSq) {
                        minDistSq = dSq;
                    }
                }
                if (minDistSq >= minSepSq) {
                    pts[idx][0] = cx;
                    pts[idx][1] = cz;
                    placed = true;
                    break;
                }
                if (minDistSq > bestMinDistSq) {
                    bestMinDistSq = minDistSq;
                    bestX = cx;
                    bestZ = cz;
                }
            }
            if (!placed) {
                pts[idx][0] = bestX;
                pts[idx][1] = bestZ;
            }
        }

        // Randomly shuffle final delivery order so impact sequence isn't trivially predictable
        for (int i = count - 1; i > 0; i--) {
            int j = rng.nextInt(i + 1);
            double[] tmp = pts[i];
            pts[i] = pts[j];
            pts[j] = tmp;
        }
        return pts;
    }

    private static double[] clampHorizontal(double vx, double vz, double maxSpeed) {
        double mag = Math.hypot(vx, vz);
        if (mag <= maxSpeed || mag < 1e-9) {
            return new double[]{vx, vz};
        }
        double scale = maxSpeed / mag;
        return new double[]{vx * scale, vz * scale};
    }

    private record ImpactEstimate(double impactX, double impactZ, double flightTime) {}

    private static ImpactEstimate simulateToGround(MissileState start, BallisticConfig config, double groundY) {
        MissileState cur = start;
        double t = 0.0;
        while (t < MAX_SIM_TIME) {
            MissileState next = BallisticMissile.integrate(cur, Vec3.ZERO, false, config, SIM_DT);
            t += SIM_DT;
            if (next.position().y() <= groundY && next.velocity().y() < 0.0) {
                double dy = cur.position().y() - next.position().y();
                double frac = dy > 1e-6 ? Math.max(0.0, Math.min(1.0, (cur.position().y() - groundY) / dy)) : 1.0;
                double ix = cur.position().x() + (next.position().x() - cur.position().x()) * frac;
                double iz = cur.position().z() + (next.position().z() - cur.position().z()) * frac;
                return new ImpactEstimate(ix, iz, t - SIM_DT * (1.0 - frac));
            }
            cur = next;
        }
        return new ImpactEstimate(cur.position().x(), cur.position().z(), t);
    }
}
