package com.conasg.modernwarfare.core.vehicle;

import com.conasg.modernwarfare.core.math.Vec3;

import java.util.List;

/**
 * How a gun is loaded that takes one heavy round at a time, by hand. Somebody in the loader's seat makes it much
 * quicker, but whoever is in the turret can manage without.
 *
 * @param seats  the loaders'
 * @param ticks  how long a round takes with nobody helping
 * @param helped how long it takes with every loader at work
 * @param rack   where rounds are taken from, from the ring with the turret facing forwards
 * @param breech where they go in, from the trunnion with the gun level
 */
public record LoaderSpec(List<Integer> seats, int ticks, int helped, Vec3 rack, Vec3 breech) {

    public LoaderSpec {
        seats = List.copyOf(seats);
    }

    /**
     * The share of a round that is loaded in one tick.
     *
     * @param manned  whether anybody is in the turret
     * @param helping how many loaders are at work
     */
    public double work(boolean manned, int helping) {
        return manned || helping > 0 ? 1.0 / ticks + (1.0 / helped - 1.0 / ticks) * helping / seats.size() : 0;
    }
}
