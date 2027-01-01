package com.conasg.modernwarfare.core.charge;

import java.util.Locale;

/** What can be laid and left to go off later. */
public enum ChargeKind {
    ANTI_TANK_MINE(0.32, 0.12, true),
    ANTI_PERSONNEL_MINE(0.17, 0.11, true),
    CLAYMORE(0.24, 0.30, false),
    C4(0.17, 0.12, false),
    /** From a howitzer shell. Small, but enough for a track. It is never laid by hand, buried or picked up. */
    SCATTERED_MINE(0.18, 0.13, true);

    /** Ticks after it is laid before anything can set it off by touching it. */
    public static final int ARMS = 60;

    /** How far off, in blocks, a small mine still sets off the next one: the block beside it, but not the one after. */
    private static final double NEXT_BLOCK = 1.3;

    private final double radius;
    private final double height;
    private final boolean buried;

    ChargeKind(double radius, double height, boolean buried) {
        this.radius = radius;
        this.height = height;
        this.buried = buried;
    }

    public double radius() {
        return radius;
    }

    public double height() {
        return height;
    }

    /** Whether it came out of a shell. */
    public boolean isScattered() {
        return this == SCATTERED_MINE;
    }

    /** Whether it goes off when stepped on or driven over. All but scattered ones can be dug into the ground. */
    public boolean isMine() {
        return buried;
    }

    /** Whether a detonator sets it off. */
    public boolean isFired() {
        return !buried;
    }

    /**
     * Whether it sets off another charge this far away whatever the pressure there. The small mine's blast is
     * too weak for that by itself; the others reach further with theirs.
     */
    public boolean setsOff(double away) {
        return this == ANTI_PERSONNEL_MINE && away <= NEXT_BLOCK;
    }

    /** The name of its item and its model. */
    public String id() {
        return name().toLowerCase(Locale.ROOT);
    }
}
