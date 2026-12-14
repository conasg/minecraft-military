package com.conasg.modernwarfare.core;

import com.conasg.modernwarfare.core.math.Vec3;

/**
 * What a missile is flying at — abstracted so guidance can target either a fixed point (a ground
 * strike) or a moving thing (an interceptor homing on a tracked threat). The integration layer
 * implements the moving case by reading a tracked entity's live position; tests use a synthetic mover.
 */
public interface TargetSource {

    /** Current target position. */
    Vec3 position();

    /** Current target velocity (blocks/s); zero for a fixed point. */
    Vec3 velocity();

    /**
     * Current target acceleration (blocks/s²); zero for powered/level movers. A coasting
     * ballistic target reports gravity here, which is what lets an ABM's lead solve meet an
     * accelerating arc instead of aiming where a constant-velocity target would have been.
     */
    default Vec3 acceleration() {
        return Vec3.ZERO;
    }

    /** Whether the target still exists (a track can be lost / the entity removed). */
    default boolean isValid() {
        return true;
    }

    /** A stationary point target. */
    static TargetSource fixed(Vec3 point) {
        return new TargetSource() {
            @Override
            public Vec3 position() {
                return point;
            }

            @Override
            public Vec3 velocity() {
                return Vec3.ZERO;
            }
        };
    }
}
