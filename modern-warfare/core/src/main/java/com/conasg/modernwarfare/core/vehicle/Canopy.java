package com.conasg.modernwarfare.core.vehicle;

import com.conasg.modernwarfare.core.math.Vec3;

/** How somebody comes down under a parachute. Speeds are in blocks per tick, as the game has them for people. */
public final class Canopy {

    /** How fast it comes down, and how fast it can be steered along. */
    public static final double SINKS = 0.17;
    public static final double DRIVES = 0.24;
    /** Ticks until it is full. */
    public static final int FILLS = 24;
    /** What the game takes off everybody's upward speed each tick. */
    private static final double FALL = 0.08;
    private static final double SLOWS = 0.24;
    private static final double TURNS = 0.05;

    private Canopy() {
    }

    /** How far open it is, from 0 to 1, so many ticks after it was pulled. It opens slowly at first, then with a jerk. */
    public static double open(double ticks) {
        double t = Math.clamp(ticks / FILLS, 0, 1);
        return t * t * (3 - 2 * t);
    }

    /**
     * The speed for the coming tick.
     *
     * @param yaw     which way they look, in the game's degrees
     * @param forward 1 to glide that way, -1 to glide backwards
     * @param left    the same to the left
     */
    public static Vec3 ride(Vec3 velocity, double ticks, double yaw, double forward, double left) {
        double open = open(ticks);
        double y = velocity.y();
        if (y < -SINKS || open >= 1) {
            y += (FALL + (-SINKS - FALL - y) * SLOWS) * open;
        }
        double turn = Math.toRadians(yaw);
        double hard = Math.max(1, Math.hypot(forward, left));
        double x = (-Math.sin(turn) * forward + Math.cos(turn) * left) / hard * DRIVES;
        double z = (Math.cos(turn) * forward + Math.sin(turn) * left) / hard * DRIVES;
        // It drags more the faster it is pulled along
        double grip = Math.min(0.5, TURNS + 0.25 * velocity.horizontalLength()) * open;
        return new Vec3(velocity.x() + (x - velocity.x()) * grip, y, velocity.z() + (z - velocity.z()) * grip);
    }
}
