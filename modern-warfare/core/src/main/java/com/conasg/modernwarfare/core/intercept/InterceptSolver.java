package com.conasg.modernwarfare.core.intercept;

import com.conasg.modernwarfare.core.math.Vec3;

import java.util.Optional;

/**
 * The intercept-lead solve: when and where does an interceptor launched from {@code launchPos} at a
 * constant {@code speed} meet a target moving at constant velocity? It's the time-to-intercept
 * quadratic — solve {@code |R + V·t| = speed·t} for the earliest positive {@code t}. No positive
 * root means the interceptor can never catch the target, which is exactly the "don't waste a missile"
 * signal {@code FireControl} needs (spec §7).
 */
public final class InterceptSolver {

    private InterceptSolver() {
    }

    /** Where ({@link #point}) and when ({@link #time}, seconds) the intercept occurs. */
    public record Solution(Vec3 point, double time) {
    }

    /**
     * Lead solve against a <b>constant-acceleration</b> target — a coasting ballistic arc is
     * {@code accel = gravity}. No closed form (quartic), so: fixed-point iteration on
     * {@code t = |p(t) − launch| / speed} with {@code p(t) = pos + vel·t + ½·accel·t²}, seeded by
     * the constant-velocity solution. Divergence or non-convergence = uncatchable = empty.
     */
    public static Optional<Solution> solve(Vec3 launchPos, double speed, Vec3 targetPos, Vec3 targetVel,
                                           Vec3 targetAccel) {
        if (targetAccel.lengthSq() < 1e-12) {
            return solve(launchPos, speed, targetPos, targetVel);
        }
        double t = solve(launchPos, speed, targetPos, targetVel)
                .map(Solution::time)
                .orElse(targetPos.distance(launchPos) / Math.max(1e-9, speed));
        for (int i = 0; i < 60; i++) {
            Vec3 future = targetPos.add(targetVel.scale(t)).add(targetAccel.scale(0.5 * t * t));
            double next = future.distance(launchPos) / speed;
            if (!Double.isFinite(next) || next <= 0 || next > 600) {
                return Optional.empty();
            }
            if (Math.abs(next - t) < 1e-4) {
                return Optional.of(new Solution(
                        targetPos.add(targetVel.scale(next)).add(targetAccel.scale(0.5 * next * next)), next));
            }
            t = 0.5 * (t + next); // damped update: the raw map oscillates on steep arcs
        }
        return Optional.empty(); // diverging geometry — don't waste a missile
    }

    public static Optional<Solution> solve(Vec3 launchPos, double speed, Vec3 targetPos, Vec3 targetVel) {
        Vec3 r = targetPos.sub(launchPos);  // relative position
        Vec3 v = targetVel;                 // relative velocity (launcher assumed stationary)

        double a = v.dot(v) - speed * speed;
        double b = 2.0 * r.dot(v);
        double c = r.dot(r);

        double t;
        if (Math.abs(a) < 1e-9) {
            // Target closing/opening at the interceptor's own speed: the quadratic degenerates to linear.
            if (Math.abs(b) < 1e-9) {
                return Optional.empty();
            }
            t = -c / b;
        } else {
            double disc = b * b - 4.0 * a * c;
            if (disc < 0) {
                return Optional.empty(); // never meet — uncatchable
            }
            double root = Math.sqrt(disc);
            t = smallestPositive((-b - root) / (2.0 * a), (-b + root) / (2.0 * a));
        }

        if (!Double.isFinite(t) || t <= 0) {
            return Optional.empty();
        }
        return Optional.of(new Solution(targetPos.add(targetVel.scale(t)), t));
    }

    private static double smallestPositive(double x, double y) {
        double lo = Math.min(x, y);
        double hi = Math.max(x, y);
        if (lo > 0) {
            return lo;
        }
        return hi > 0 ? hi : Double.NaN;
    }
}
