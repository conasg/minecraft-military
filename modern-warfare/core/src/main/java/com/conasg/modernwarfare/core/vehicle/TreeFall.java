package com.conasg.modernwarfare.core.vehicle;

/**
 * How a tree goes over once something heavy has broken its trunk: slowly at first, then all at once. Whatever struck it
 * drives on and bears it down, so a fast tank does not go through a trunk that is still standing.
 */
public final class TreeFall {

    /** From upright to lying down, in radians. */
    public static final double DOWN = Math.PI / 2;

    private static final double TICK = 0.05;
    private static final double GRAVITY = 9.81;
    /** Branches catch the air, so it falls more gently than a bare pole. */
    private static final double DRAG = 0.9;
    /** The push is shared out over the lower trunk only, and never throws a tree flat at once. */
    private static final double HARDEST_PUSH = 0.9;

    /** How far above the ground a tank's nose leans on it, in blocks. */
    private static final double NOSE = 1.2;

    private final double height;
    private final double push;
    private double driven;
    private double angle;
    private double speed;

    /**
     * @param height of the tree
     * @param push   how fast what struck it was going, in blocks per second
     */
    public TreeFall(double height, double push) {
        this.height = Math.max(1, height);
        this.push = push;
        this.speed = Math.clamp(push / this.height, 0.25, HARDEST_PUSH);
    }

    /** One tick. A pole that tips about its foot. */
    public void tick() {
        if (isDown()) {
            return;
        }
        double pull = 1.5 * GRAVITY / height * Math.sin(angle);
        speed += (pull - DRAG * speed * speed) * TICK;
        driven += push * TICK;
        angle = Math.min(DOWN, Math.max(angle + speed * TICK, Math.atan(driven / NOSE)));
    }

    /** How far over it is, in radians. */
    public double angle() {
        return angle;
    }

    public boolean isDown() {
        return angle >= DOWN;
    }
}
