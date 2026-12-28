package com.conasg.modernwarfare.core.charge;

/** Digging a mine in, a little with each stroke of the shovel. Some of it always shows. */
public final class Burial {

    public static final int DEEPEST = 4;
    /** What still sticks out in the end, in blocks. */
    private static final double SHOWS = 0.025;

    private Burial() {
    }

    public static int dig(int depth, boolean out) {
        return Math.clamp(depth + (out ? -1 : 1), 0, DEEPEST);
    }

    /** How far down it sits, in blocks. */
    public static double sunk(ChargeKind kind, int depth) {
        return kind.isMine() ? (kind.height() - SHOWS) * Math.clamp(depth, 0, DEEPEST) / DEEPEST : 0;
    }
}
