package com.conasg.modernwarfare.core.intercept;

import com.conasg.modernwarfare.core.math.Vec3;

/** Strips of foil and burning flares, slowing down and sinking. A rocket that passes near may go after them instead. */
public final class DecoyCloud {

    public static final int LIFETIME = 85;
    /** How near a rocket must come to be fooled, in blocks. */
    public static final double REACH = 28;
    /** The same for a Hellfire, which is so fast that it needs more room to turn away. */
    public static final double REACH_FAST = 55;
    /** How often it works. A rocket gets one roll for each cloud it meets, and one more as it bursts. */
    public static final double CHANCE = 0.30;

    private static final double TICK = 0.05;
    private static final double KEEPS_SPEED = 0.93;
    private static final double SINKS = 0.09;

    private Vec3 position;
    private Vec3 velocity;
    private int left = LIFETIME;

    /** @param velocity blocks per second */
    public DecoyCloud(Vec3 position, Vec3 velocity) {
        this.position = position;
        this.velocity = velocity;
    }

    public Vec3 position() {
        return position;
    }

    public Vec3 velocity() {
        return velocity;
    }

    public int ticksLeft() {
        return left;
    }

    public void tick() {
        left--;
        position = position.add(velocity.scale(TICK));
        velocity = velocity.scale(KEEPS_SPEED).add(0, -SINKS, 0);
    }

    public boolean reaches(Vec3 rocket) {
        return reaches(rocket, REACH);
    }

    public boolean reaches(Vec3 rocket, double from) {
        return position.distance(rocket) <= from;
    }
}
