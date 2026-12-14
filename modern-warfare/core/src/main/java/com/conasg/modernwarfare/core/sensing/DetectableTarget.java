package com.conasg.modernwarfare.core.sensing;

import com.conasg.modernwarfare.core.math.Vec3;

/**
 * Ground truth offered to a {@link Sensor}: a thing in the world that could be detected, with a
 * stable id and its true position/velocity. The integration layer builds these from world entities
 * (or other sensors' tracks, for fusion); the sensor decides what it can actually see.
 *
 * @param id        stable identity (e.g. the entity id) so observations of the same thing correlate
 * @param position  true position
 * @param velocity  true velocity (blocks/s)
 * @param signature how conspicuous the target is: scales the sensor's detection range. 1 = a
 *                  normal airframe; a boosting ballistic missile's motor plume is far bigger
 *                  (launch detection — the early-warning staple)
 */
public record DetectableTarget(long id, Vec3 position, Vec3 velocity, double signature) {

    /** A normal (signature 1) target. */
    public DetectableTarget(long id, Vec3 position, Vec3 velocity) {
        this(id, position, velocity, 1.0);
    }
}
