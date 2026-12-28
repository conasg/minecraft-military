package com.conasg.modernwarfare.core.grenade;

import com.conasg.modernwarfare.core.math.Vec3;

/** How a grenade flies, bounces and rolls. Speeds are in blocks per tick. */
public final class Throw {

    /** Ticks to hold it before it can be thrown, and until it goes as far as it can. */
    public static final int LEAST_TICKS = 5;
    public static final int FULL_TICKS = 22;
    private static final double SLOWEST = 0.45;
    private static final double FASTEST = 1.25;

    private static final double GRAVITY = 0.05;
    private static final double AIR = 0.99;
    private static final double WATER = 0.80;
    /** How much of its speed a bounce leaves: straight back, and along the surface. */
    private static final double SPRING = 0.34;
    private static final double SLIDE = 0.70;
    /** Slower than this it no longer jumps, and slower than that it stops rolling. */
    private static final double SETTLES = 0.10;
    private static final double STOPS = 0.015;
    /** Rolling along the ground, for each tick. */
    private static final double ROLLS = 0.86;

    private Throw() {
    }

    public static boolean isReady(int heldTicks) {
        return heldTicks >= LEAST_TICKS;
    }

    public static double speed(int heldTicks) {
        double held = Math.clamp((heldTicks - LEAST_TICKS) / (double) (FULL_TICKS - LEAST_TICKS), 0, 1);
        return SLOWEST + (FASTEST - SLOWEST) * held;
    }

    public static Vec3 fall(Vec3 velocity, boolean inWater) {
        return velocity.add(0, -GRAVITY, 0).scale(inWater ? WATER : AIR);
    }

    /**
     * Off a surface.
     *
     * @param out which way the surface faces, of length 1
     */
    public static Vec3 bounce(Vec3 velocity, Vec3 out) {
        double into = -velocity.dot(out);
        if (into <= 0) {
            return velocity;
        }
        Vec3 along = velocity.add(out.scale(into));
        boolean lies = out.y() > 0.7 && into < SETTLES;
        if (lies) {
            Vec3 rolling = along.scale(ROLLS);
            return rolling.length() < STOPS ? Vec3.ZERO : rolling;
        }
        return along.scale(SLIDE).add(out.scale(into * SPRING));
    }

    /** Off a body, which takes most of its speed. */
    public static Vec3 drop(Vec3 velocity) {
        return new Vec3(velocity.x() * -0.12, velocity.y() * 0.4, velocity.z() * -0.12);
    }
}
