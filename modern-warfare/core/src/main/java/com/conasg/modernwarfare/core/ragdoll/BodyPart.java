package com.conasg.modernwarfare.core.ragdoll;

import com.conasg.modernwarfare.core.math.Vec3;

/**
 * The six boxes a player is made of, as the game draws them. In each part's own space +Y goes toward the head, +Z ahead and +X
 * to the left, with the origin in its middle. None of them bends: what elbows and knees would do, a limb does by sliding at
 * its joint ({@link GetUp}).
 */
public enum BodyPart {
    TORSO(4, 6, 2, 34, Vec3.ZERO, Vec3.ZERO),
    HEAD(4, 4, 4, 6, new Vec3(0, 6, 0), new Vec3(0, -4, 0)),
    RIGHT_ARM(2, 6, 2, 5, new Vec3(-5, 4, 0), new Vec3(1, 4, 0)),
    LEFT_ARM(2, 6, 2, 5, new Vec3(5, 4, 0), new Vec3(-1, 4, 0)),
    RIGHT_LEG(2, 6, 2, 12, new Vec3(-1.9, -6, 0), new Vec3(0, 6, 0)),
    LEFT_LEG(2, 6, 2, 12, new Vec3(1.9, -6, 0), new Vec3(0, 6, 0));

    /** A sixteenth of a block, at the size the game draws players. */
    public static final double DOT = 0.9375 / 16;
    /** From the joint to the end of an arm or a leg. */
    public static final double ARM = 10 * DOT;
    public static final double LEG = 12 * DOT;

    private final Vec3 half;
    private final double mass;
    private final Vec3 socket;
    private final Vec3 joint;

    BodyPart(double x, double y, double z, double mass, Vec3 socket, Vec3 joint) {
        this.half = new Vec3(x, y, z).scale(DOT);
        this.mass = mass;
        this.socket = socket.scale(DOT);
        this.joint = joint.scale(DOT);
    }

    /** Half its size. */
    public Vec3 half() {
        return half;
    }

    /** Kilograms. */
    public double mass() {
        return mass;
    }

    /** Where it is joined to the torso, in the torso's space. */
    public Vec3 socket() {
        return socket;
    }

    /** The same place in its own space. */
    public Vec3 joint() {
        return joint;
    }

    public boolean isArm() {
        return this == RIGHT_ARM || this == LEFT_ARM;
    }

    public boolean isLeg() {
        return this == RIGHT_LEG || this == LEFT_LEG;
    }

    /** -1 for what is on the right, 1 for what is on the left. */
    public int side() {
        return (int) Math.signum(socket.x());
    }
}
