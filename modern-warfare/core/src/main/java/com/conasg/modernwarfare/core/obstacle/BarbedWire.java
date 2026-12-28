package com.conasg.modernwarfare.core.obstacle;

import com.conasg.modernwarfare.core.charge.Tread;
import com.conasg.modernwarfare.core.math.Vec3;
import com.conasg.modernwarfare.core.vehicle.VehicleSpec;
import com.conasg.modernwarfare.core.vehicle.VehicleState;

/** What a block of barbed wire does to whoever gets into it. */
public final class BarbedWire {

    /** How many blocks one roll of the arm lays. */
    public static final int STRETCH = 5;
    /** Share of their speed that somebody keeps in it, along the ground and up. */
    public static final double KEEPS = 0.25;
    public static final double KEEPS_UP = 0.05;
    /** The same once a vehicle has rolled it flat. */
    public static final double KEEPS_FLAT = 0.7;
    /** Half a heart, for each half second that somebody struggles in it. */
    public static final float SCRATCH = 1;
    /** Whoever stands still in it is not cut, nor by moving less than this in a tick. */
    public static final double STILL = 0.003;
    private static final double HALF = 0.45;
    private static final double TICK = 0.05;

    private BarbedWire() {
    }

    /**
     * Which tyre it bursts now.
     *
     * @param at   the middle of the wire, on the ground
     * @param flat one bit for each wheel whose tyre is gone already
     * @return the wheel, or -1. Tracks do not mind it
     */
    public static int bursts(VehicleSpec spec, VehicleState state, Vec3 at, int flat) {
        if (spec.tracks().isPresent()) {
            return -1;
        }
        int wheel = Tread.over(spec, state, at, HALF, TICK);
        return wheel >= 0 && (flat & 1 << wheel) == 0 ? wheel : -1;
    }
}
