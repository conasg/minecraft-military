package com.conasg.modernwarfare.core.warhead;

import com.conasg.modernwarfare.core.MissileConfig;
import com.conasg.modernwarfare.core.math.Vec3;

/**
 * Everything a warhead needs to decide its effect, supplied by the {@code FlightController}
 * at the moment of impact. Pure data — no world handle.
 *
 * @param impactPoint    where the missile struck
 * @param impactVelocity its velocity at impact (for kinetic energy / impact-angle logic)
 * @param onTarget       true if this was a hit on the designated target; false if it struck
 *                       terrain short of it (a crash)
 * @param config         the missile's tunables
 */
public record ImpactContext(Vec3 impactPoint, Vec3 impactVelocity, boolean onTarget, MissileConfig config) {

    /** Impact speed in blocks/s. */
    public double impactSpeed() {
        return impactVelocity.length();
    }

    /** Angle below horizontal of the impact velocity, in degrees (90 = straight down, 0 = level). */
    public double impactAngleDeg() {
        double s = impactSpeed();
        if (s < 1e-6) {
            return 0.0;
        }
        return Math.toDegrees(Math.asin(Vec3.clamp(-impactVelocity.y() / s, -1.0, 1.0)));
    }
}
