package com.conasg.modernwarfare.core.ballistic;

import com.conasg.modernwarfare.core.MissileState;
import com.conasg.modernwarfare.core.math.Vec3;

import java.util.Optional;

/**
 * The ballistic fire solution: which loft angle (and bearing) lands the arc on the target. Since
 * the missile is unguided after burnout, this <i>is</i> the accuracy of the weapon.
 *
 * <p>Azimuth is the direct bearing (no wind, drag doesn't curve sideways). Loft is found by
 * bisection on the <b>lofted branch</b> — between {@code minLoftDeg} (flattest = maximum range)
 * and {@code maxLoftDeg} (near-vertical = minimum range) the simulated range is monotonically
 * decreasing in loft, and the high arc gives the dramatic apogee and the steep, hard-to-intercept
 * reentry. Each candidate is evaluated by simulating the full boost+coast profile with
 * {@link BallisticMissile}'s own physics at the same integration step the entity flies, so the
 * prediction and the flight agree to within a fraction of the hit radius.
 *
 * <p>Empty result = no solution: target beyond maximum range, or inside the minimum range that
 * even a near-vertical shot overflies. Don't waste a round.
 */
public final class BallisticSolver {

    /** Matches the integration layer's substep (4 × per tick at 20 Hz), so prediction == flight. */
    public static final double DT = 1.0 / 80;

    private static final int BISECT_ITERS = 48;

    private BallisticSolver() {
    }

    /**
     * @param loftRad    loft angle above horizontal at burnout (radians)
     * @param azimuthRad bearing to the target, {@code atan2(dx, dz)} (radians)
     * @param flightTime predicted total time of flight (s)
     * @param apogee     predicted peak altitude (blocks, absolute y)
     * @param impact     predicted impact point (at the target's elevation)
     */
    public record Solution(double loftRad, double azimuthRad, double flightTime, double apogee, Vec3 impact) {
    }

    /**
     * The <b>flat branch</b>: artillery. Between {@code minLoftDeg} and {@code maxLoftDeg}
     * (≤ 45°) range is monotonically <i>increasing</i> in loft, giving the low, fast, short
     * trajectories of rocket artillery — the opposite end of the arc from {@link #solve}'s
     * lofted branch. Empty = outside the envelope.
     */
    public static Optional<Solution> solveFlat(Vec3 launch, Vec3 target, BallisticConfig cfg) {
        double wantedRange = launch.horizontalDistance(target);
        double azimuth = Math.atan2(target.x() - launch.x(), target.z() - launch.z());
        double lo = Math.toRadians(cfg.minLoftDeg());
        double hi = Math.toRadians(Math.min(45.0, cfg.maxLoftDeg()));

        Sim steepest = simulate(launch, target.y(), hi, azimuth, cfg);   // max range on this branch
        if (steepest == null || wantedRange > steepest.range() + cfg.hitRadius()) {
            return Optional.empty();
        }
        Sim flattest = simulate(launch, target.y(), lo, azimuth, cfg);   // min range
        if (flattest != null && wantedRange < flattest.range() - cfg.hitRadius()) {
            return Optional.empty();
        }

        Sim best = steepest;
        for (int i = 0; i < BISECT_ITERS; i++) {
            double mid = (lo + hi) / 2;
            Sim sim = simulate(launch, target.y(), mid, azimuth, cfg);
            // Increasing branch: too-short → steeper (lo up); null (never landed) → flatter.
            if (sim != null && sim.range() < wantedRange) {
                lo = mid;
            } else {
                hi = mid;
            }
            if (sim != null) {
                best = Math.abs(sim.range() - wantedRange) < Math.abs(best.range() - wantedRange) ? sim : best;
            }
        }

        if (Math.abs(best.range() - wantedRange) > cfg.hitRadius()) {
            return Optional.empty();
        }
        Vec3 hdir = new Vec3(Math.sin(azimuth), 0, Math.cos(azimuth));
        Vec3 impact = launch.add(hdir.scale(best.range())).withY(target.y());
        return Optional.of(new Solution(best.loftRad(), azimuth, best.time(), best.apogee(), impact));
    }

    public static Optional<Solution> solve(Vec3 launch, Vec3 target, BallisticConfig cfg) {
        double wantedRange = launch.horizontalDistance(target);
        double azimuth = Math.atan2(target.x() - launch.x(), target.z() - launch.z());
        double lo = Math.toRadians(cfg.minLoftDeg());
        double hi = Math.toRadians(cfg.maxLoftDeg());

        Sim flattest = simulate(launch, target.y(), lo, azimuth, cfg);
        if (flattest == null || wantedRange > flattest.range() + cfg.hitRadius()) {
            return Optional.empty(); // beyond maximum range
        }
        Sim steepest = simulate(launch, target.y(), hi, azimuth, cfg);
        if (steepest != null && wantedRange < steepest.range() - cfg.hitRadius()) {
            return Optional.empty(); // inside minimum range — even near-vertical overflies
        }

        Sim best = flattest;
        for (int i = 0; i < BISECT_ITERS; i++) {
            double mid = (lo + hi) / 2;
            Sim sim = simulate(launch, target.y(), mid, azimuth, cfg);
            // A null sim never came down inside maxFlightTime (over-lofted) — treat as too short.
            if (sim != null && sim.range() > wantedRange) {
                lo = mid;
            } else {
                hi = mid;
            }
            if (sim != null) {
                best = Math.abs(sim.range() - wantedRange) < Math.abs(best.range() - wantedRange) ? sim : best;
            }
        }

        if (Math.abs(best.range() - wantedRange) > cfg.hitRadius()) {
            return Optional.empty(); // didn't converge (shouldn't happen on the monotone branch)
        }
        Vec3 hdir = new Vec3(Math.sin(azimuth), 0, Math.cos(azimuth));
        Vec3 impact = launch.add(hdir.scale(best.range())).withY(target.y());
        return Optional.of(new Solution(best.loftRad(), azimuth, best.time(), best.apogee(), impact));
    }

    /**
     * The reachable range band [min, max] from {@code launch} against targets at {@code targetY} —
     * what fire control quotes when it refuses a mission. {@code flatBranch} = artillery
     * (minLoft..45°, increasing); otherwise the lofted branch (range decreasing in loft).
     * Either bound is NaN if that boundary shot never lands inside the flight-time budget.
     */
    public static double[] envelope(Vec3 launch, double targetY, BallisticConfig cfg, boolean flatBranch) {
        double lo = Math.toRadians(cfg.minLoftDeg());
        double hi = Math.toRadians(flatBranch ? Math.min(45.0, cfg.maxLoftDeg()) : cfg.maxLoftDeg());
        double az = 0; // range is azimuth-independent (no wind)
        Sim loSim = simulate(launch, targetY, lo, az, cfg);
        Sim hiSim = simulate(launch, targetY, hi, az, cfg);
        double loRange = loSim != null ? loSim.range() : Double.NaN;
        double hiRange = hiSim != null ? hiSim.range() : Double.NaN;
        return flatBranch
                ? new double[]{loRange, hiRange}   // flat: flattest = min, steepest = max
                : new double[]{hiRange, loRange};  // lofted: steepest = min, flattest = max
    }

    /**
     * How long the motor must burn, up to {@code cfg.burnTime()}, for a rocket that leaves at a fixed angle to come
     * down on the target. Real guided rockets always burn all of it and weave to lose what they do not need.
     *
     * @return the config with that burn, or nothing if it is too far
     */
    public static Optional<BallisticConfig> solveBurn(Vec3 launch, Vec3 target, double loftRad, BallisticConfig cfg) {
        double wanted = launch.horizontalDistance(target);
        double lo = 0;
        double hi = cfg.burnTime();
        Sim furthest = simulate(launch, target.y(), loftRad, 0, cfg);
        if (furthest == null || furthest.range() < wanted) {
            return Optional.empty();
        }
        for (int i = 0; i < 20; i++) {
            double middle = (lo + hi) / 2;
            Sim sim = simulate(launch, target.y(), loftRad, 0, cfg.withBurnTime(middle));
            if (sim == null || sim.range() < wanted) {
                lo = middle;
            } else {
                hi = middle;
            }
        }
        return Optional.of(cfg.withBurnTime(hi));
    }

    /** Where a rocket comes down if it leaves pointing this way, or nothing if it never does. */
    public static Optional<Solution> fly(Vec3 launch, double loftRad, double azimuthRad, double targetY,
                                         BallisticConfig cfg) {
        Sim sim = simulate(launch, targetY, loftRad, azimuthRad, cfg);
        if (sim == null) {
            return Optional.empty();
        }
        Vec3 way = new Vec3(Math.sin(azimuthRad), 0, Math.cos(azimuthRad));
        return Optional.of(new Solution(loftRad, azimuthRad, sim.time(), sim.apogee(),
                launch.add(way.scale(sim.range())).withY(targetY)));
    }

    /** How high the ground is at a place, or NaN if nobody knows. */
    public interface Heights {
        double at(double x, double z);
    }

    /**
     * The first piece of land that a rocket would hit on its way.
     *
     * @param way   which way it leaves
     * @param range blocks to the target; the last tenth of the way does not count
     */
    public static Optional<Vec3> firstObstacle(Vec3 launch, Vec3 way, double range, BallisticConfig cfg, Heights ground) {
        double loft = Math.asin(Vec3.clamp(way.y(), -1, 1));
        double azimuth = Math.atan2(way.x(), way.z());
        MissileState s = new MissileState(launch, BallisticMissile.initialVelocity(loft, azimuth, cfg));
        double looked = 0;
        for (double t = 0; t < cfg.maxFlightTime(); t += DT) {
            boolean thrusting = cfg.motorLit(t);
            s = BallisticMissile.integrate(s, thrusting ? BallisticMissile.boostAttitude(t, loft, azimuth, cfg) : Vec3.ZERO,
                    thrusting, cfg, DT);
            double gone = s.position().horizontalDistance(launch);
            if (gone > range * 0.9) {
                break;
            }
            if (gone - looked < 4) {
                continue;
            }
            looked = gone;
            double height = ground.at(s.position().x(), s.position().z());
            if (height > s.position().y()) { // false for NaN
                return Optional.of(s.position().withY(height));
            }
        }
        return Optional.empty();
    }

    private record Sim(double loftRad, double range, double time, double apogee) {
    }

    /**
     * Fly the full profile at a candidate loft and return the horizontal range where the
     * descending arc crosses the target's elevation (sub-step interpolated), or {@code null} if
     * it never comes down within the flight-time budget.
     */
    private static Sim simulate(Vec3 launch, double targetY, double loftRad, double azimuthRad,
                                BallisticConfig cfg) {
        MissileState s = new MissileState(launch, BallisticMissile.initialVelocity(loftRad, azimuthRad, cfg));
        double t = 0;
        double apogee = launch.y();
        while (t < cfg.maxFlightTime()) {
            boolean thrusting = cfg.motorLit(t);
            Vec3 attitude = thrusting
                    ? BallisticMissile.boostAttitude(t, loftRad, azimuthRad, cfg) : Vec3.ZERO;
            MissileState next = BallisticMissile.integrate(s, attitude, thrusting, cfg, DT);
            apogee = Math.max(apogee, next.position().y());
            if (t >= cfg.burnoutTime() && next.velocity().y() < 0 && next.position().y() <= targetY) {
                double f = Vec3.clamp((s.position().y() - targetY)
                        / Math.max(1e-9, s.position().y() - next.position().y()), 0.0, 1.0);
                Vec3 crossing = s.position().lerp(next.position(), f);
                return new Sim(loftRad, crossing.horizontalDistance(launch), t, apogee);
            }
            s = next;
            t += DT;
        }
        return null;
    }
}
