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

    /**
     * Where and when an interceptor launched now meets the target, or empty if it can't be caught in time
     * or would be met closer than {@code minimumRange} to the tube.
     */
    public static Optional<InterceptSolver.Solution> solve(Vec3 tube, MissileConfig config, double minimumRange,
                                                           Vec3 targetPos, Vec3 targetVel, Vec3 targetAccel) {
        double delay = delay(config);
        Vec3 later = targetPos.add(targetVel.scale(delay)).add(targetAccel.scale(0.5 * delay * delay));
        Vec3 laterVel = targetVel.add(targetAccel.scale(delay));
        return InterceptSolver.solve(tube.add(0.0, coastHeight(config), 0.0), config.terminalSpeed(),
                        later, laterVel, targetAccel)
                .map(s -> new InterceptSolver.Solution(s.point(), s.time() + delay))
                .filter(s -> s.time() <= config.maxFlightTime() && s.point().distance(tube) >= minimumRange);
    }
}
