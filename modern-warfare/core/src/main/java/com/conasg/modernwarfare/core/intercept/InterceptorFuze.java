package com.conasg.modernwarfare.core.intercept;

import com.conasg.modernwarfare.core.math.Vec3;

/**
 * Decides when an interceptor may burst, and when it should give up and destroy itself somewhere harmless.
 * It cannot burst close to its own battery, and it never dives after a target that is already gone.
 */
public final class InterceptorFuze {

    /** Climb at least this far above the ground before self-destructing. */
    private static final double SAFE_HEIGHT = 30.0;
    /** Give up climbing after this long and self-destruct regardless. */
    private static final double MAX_CLIMB_SECONDS = 2.5;
    /** Having come this close, and then not closer for this long, it has missed for good. */
    private static final double NEAR_MISS_RANGE = 40.0;
    private static final double GIVE_UP_SECONDS = 4.0;

    private final double armingDistance;
    private double closest = Double.POSITIVE_INFINITY;
    private double sinceClosest;
    private boolean abandoned;
    private double climbing;

    /** @param armingDistance blocks from the tube before the warhead is live */
    public InterceptorFuze(double armingDistance) {
        this.armingDistance = armingDistance;
    }

    public boolean armed(Vec3 launch, Vec3 position) {
        return position.distance(launch) >= armingDistance;
    }

    /** Whether the chase is over, because the target is gone or was missed for good. */
    public boolean abandoned() {
        return abandoned;
    }

    /** @return true when it should destroy itself now */
    public boolean update(double targetDistance, boolean targetExists, double heightAboveGround, double dt) {
        if (targetDistance < closest) {
            closest = targetDistance;
            sinceClosest = 0.0;
        } else {
            sinceClosest += dt;
        }
        if (!targetExists || (closest < NEAR_MISS_RANGE && sinceClosest > GIVE_UP_SECONDS)) {
            abandoned = true;
        }
        if (!abandoned) {
            return false;
        }
        climbing += dt;
        return heightAboveGround >= SAFE_HEIGHT || climbing >= MAX_CLIMB_SECONDS;
    }
}
