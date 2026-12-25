package com.conasg.modernwarfare.core.vehicle;

import com.conasg.modernwarfare.core.math.Vec3;

/**
 * How a gun is loaded that takes one heavy round at a time, by hand. Somebody in the loader's seat makes it much
 * quicker, but whoever is in the turret can manage without.
 *
 * @param seat   the loader's
 * @param ticks  how long a round takes with nobody helping
 * @param helped how long it takes with the loader at work
 * @param rack   where rounds are taken from, from the ring with the turret facing forwards
 * @param breech where they go in, from the trunnion with the gun level
 */
public record LoaderSpec(int seat, int ticks, int helped, Vec3 rack, Vec3 breech) {

    /** The share of a round that is loaded in one tick. */
    public double work(boolean manned, boolean helping) {
        return helping ? 1.0 / helped : manned ? 1.0 / ticks : 0;
    }
}
