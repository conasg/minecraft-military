package com.conasg.modernwarfare.core;

import com.conasg.modernwarfare.core.math.Vec3;
import com.conasg.modernwarfare.core.terrain.TerrainSampler;

/**
 * The world state guidance is allowed to see, fed in by whoever drives the missile (a unit-test
 * harness or the Minecraft integration layer). Keeping the world behind this seam — a
 * {@link TargetSource}, plain coordinates, and a {@link TerrainSampler} function — is what keeps
 * guidance free of any {@code net.minecraft} import.
 *
 * @param target  what the missile is flying at (a fixed point, or a moving track for interceptors)
 * @param terrain ground-height lookup; in-game this wraps
 *                {@code Level.getHeight(MOTION_BLOCKING_NO_LEAVES, x, z)}
 * @param config  the missile's tunables
 */
public record FlightContext(TargetSource target, TerrainSampler terrain, MissileConfig config) {

    /** The same flight toward a point this far above the target. */
    public FlightContext above(double height) {
        TargetSource on = target;
        return new FlightContext(new TargetSource() {
            @Override
            public Vec3 position() {
                return on.position().add(0, height, 0);
            }

            @Override
            public Vec3 velocity() {
                return on.velocity();
            }

            @Override
            public Vec3 acceleration() {
                return on.acceleration();
            }

            @Override
            public boolean isValid() {
                return on.isValid();
            }
        }, terrain, config);
    }

    /** Current target position (convenience). */
    public Vec3 targetPos() {
        return target.position();
    }

    /** Unit horizontal direction from {@code position} toward the target (zero if directly above/below). */
    public Vec3 horizontalBearingTo(Vec3 position) {
        return target.position().sub(position).horizontalUnit();
    }

    public double horizontalRangeTo(Vec3 position) {
        return target.position().horizontalDistance(position);
    }
}
