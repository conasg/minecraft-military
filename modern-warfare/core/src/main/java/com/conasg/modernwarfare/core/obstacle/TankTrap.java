package com.conasg.modernwarfare.core.obstacle;

/** Steel or concrete standing in the way of vehicles. */
public final class TankTrap {

    /** As tall as a fence to whoever is on foot or lands on it. */
    public static final double HEIGHT = 1.5;
    /** To anything that drives. A hull works its way up over an edge a little above its nose, given time. */
    public static final double HEIGHT_TO_VEHICLES = 4;
    /** Half as wide as it is to somebody walking by, in blocks. */
    public static final double HALF = 0.3125;

    /** The same to a vehicle. Its feet stick out, and a hull must not find a way past between two of its own corners. */
    public static final double HALF_TO_VEHICLES = 0.5;

    private TankTrap() {
    }
}
