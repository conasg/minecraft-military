package com.conasg.modernwarfare.core.intercept;

import com.conasg.modernwarfare.core.MissileConfig;
import com.conasg.modernwarfare.core.math.Vec3;
import com.conasg.modernwarfare.core.opening.ColdEject;

import java.util.Optional;

/**
 * Lead solving for an interceptor that is thrown out of its tube, slows, and only then lights its motor.
 * It reaches full speed about a second and a half behind one that leaves the tube at full speed, so the
 * battery has to aim that much further ahead.
 */
public final class ColdLaunch {

    /** The rocket must still be going this fast when it arrives, or a gentle turn would shake it off. */
    private static final double WORTHWHILE_SPEED = 60.0;
    private static final double COAST_STEP = 0.1;

    private ColdLaunch() {
    }

    /** Seconds from leaving the tube to motor light. */
    public static double coastTime(MissileConfig config) {
        return Math.max(0.0, (config.ejectSpeed() - ColdEject.IGNITION_CLIMB_SPEED) / config.gravity());
    }

    /** Blocks above the tube at motor light. */
    public static double coastHeight(MissileConfig config) {
        double t = coastTime(config);
        return config.ejectSpeed() * t - 0.5 * config.gravity() * t * t;
    }

    /** Coast plus the time lost working up to full speed. */
    public static double delay(MissileConfig config) {
        return coastTime(config) + config.terminalSpeed() / config.maxThrustAccel() * Math.log(2.0);
    }

    /** Meets the target after the motor is out, as long as the rocket still has the speed to be worth firing. */
    private static Optional<InterceptSolver.Solution> meetWhileCoasting(
            Vec3 from, MissileConfig config, double powered, Vec3 pos, Vec3 vel, Vec3 accel) {
        double top = config.terminalSpeed();
        double slowing = config.coastDragCoeff() * top;
        if (!Double.isFinite(powered) || slowing <= 0.0) {
            return Optional.empty();
        }
        double longest = (top / WORTHWHILE_SPEED - 1.0) / slowing;
        double before = 0.0;
        double gapBefore = Double.POSITIVE_INFINITY;
        for (double coasting = 0.0; coasting <= longest; coasting += COAST_STEP) {
            double t = powered + coasting;
            double flown = top * powered + Math.log1p(slowing * coasting) / config.coastDragCoeff();
            double gap = at(pos, vel, accel, t).distance(from) - flown;
            if (gap <= 0.0) {
                double share = Double.isFinite(gapBefore) ? gapBefore / (gapBefore - gap) : 1.0;
                double met = powered + before + (coasting - before) * share;
                return Optional.of(new InterceptSolver.Solution(at(pos, vel, accel, met), met));
            }
            before = coasting;
            gapBefore = gap;
        }
        return Optional.empty();
    }

    private static Vec3 at(Vec3 pos, Vec3 vel, Vec3 accel, double t) {
        return pos.add(vel.scale(t)).add(accel.scale(0.5 * t * t));
    }

    /**
     * Where and when an interceptor launched now meets the target, or empty if it can't be caught in time
     * or would be met closer than {@code minimumRange} to the tube.
     */
    public static Optional<InterceptSolver.Solution> solve(Vec3 tube, MissileConfig config, double minimumRange,
                                                           Vec3 targetPos, Vec3 targetVel, Vec3 targetAccel) {
        double delay = delay(config);
        Vec3 later = targetPos.add(targetVel.scale(delay)).add(targetAccel.scale(0.5 * delay * delay));
        Vec3 laterVel = targetVel.add(targetAccel.scale(delay));
        Vec3 from = tube.add(0.0, coastHeight(config), 0.0);
        double powered = config.burnTime() - (delay - coastTime(config));
        return InterceptSolver.solve(from, config.terminalSpeed(), later, laterVel, targetAccel)
                .filter(s -> s.time() <= powered)
                .or(() -> meetWhileCoasting(from, config, powered, later, laterVel, targetAccel))
                .map(s -> new InterceptSolver.Solution(s.point(), s.time() + delay))
                .filter(s -> s.time() <= config.maxFlightTime() && s.point().distance(tube) >= minimumRange);
    }
}
